import Foundation
import Network

/// 零第三方依赖的本地环回 HLS/MP4 媒体代理（基于苹果原生 Network.framework）：
/// 1) 注入移动端 User-Agent 与自动 302 跟随，绕过资源站防盗链；
/// 2) 实时拦截 .m3u8 播放列表并按开关执行插播广告过滤，同时提取多码率 ABR 清晰度清单；
/// 3) .ts / .m4s 切片统一经由 256MB LRU DiskMediaCache，实现拖动回看/重进秒开；
/// 4) 支持后台静默预加载下一集首段切片到同一磁盘缓存。
public final class LocalHLSProxy {

    public static let shared = LocalHLSProxy()

    private let listenerQueue = DispatchQueue(label: "com.libreplay.localproxy.listener", qos: .userInitiated)
    private let stateLock = NSLock()
    private var listener: NWListener?
    private var boundPort: UInt16 = 0
    private var adFilterEnabled: Bool = true
    private var discoveredQualities: [String: [VideoQualityOption]] = [:]

    private let session: URLSession

    public var onQualitiesDiscovered: ((String, [VideoQualityOption]) -> Void)?

    private init() {
        let config = URLSessionConfiguration.default
        config.timeoutIntervalForRequest = 10
        config.timeoutIntervalForResource = 30
        config.httpMaximumConnectionsPerHost = 16
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        config.httpAdditionalHeaders = [
            "User-Agent": CmsRepository.mobileUserAgent,
            "Accept": "*/*"
        ]
        self.session = URLSession(configuration: config)
    }

    public func setAdFilterEnabled(_ enabled: Bool) {
        stateLock.lock()
        adFilterEnabled = enabled
        stateLock.unlock()
    }

    public func isAdFilterEnabled() -> Bool {
        stateLock.lock()
        defer { stateLock.unlock() }
        return adFilterEnabled
    }

    public func cachedQualities(for originalUrl: String) -> [VideoQualityOption] {
        stateLock.lock()
        defer { stateLock.unlock() }
        return discoveredQualities[originalUrl] ?? []
    }

    @discardableResult
    public func ensureStarted() -> UInt16 {
        stateLock.lock()
        if boundPort != 0, listener != nil {
            let port = boundPort
            stateLock.unlock()
            return port
        }
        stateLock.unlock()

        let semaphore = DispatchSemaphore(value: 0)
        var startedPort: UInt16 = 0

        do {
            let params = NWParameters.tcp
            params.allowLocalEndpointReuse = true
            params.requiredLocalEndpoint = NWEndpoint.hostPort(
                host: NWEndpoint.Host.ipv4(IPv4Address.loopback),
                port: NWEndpoint.Port.any
            )

            let newListener = try NWListener(using: params)
            newListener.stateUpdateHandler = { [weak self] state in
                guard let self else { return }
                switch state {
                case .ready:
                    let p = newListener.port?.rawValue ?? 0
                    self.stateLock.lock()
                    self.boundPort = p
                    self.stateLock.unlock()
                    startedPort = p
                    semaphore.signal()
                case .failed, .cancelled:
                    self.stateLock.lock()
                    self.boundPort = 0
                    self.listener = nil
                    self.stateLock.unlock()
                    semaphore.signal()
                default:
                    break
                }
            }
            newListener.newConnectionHandler = { [weak self] connection in
                self?.handleConnection(connection)
            }
            stateLock.lock()
            self.listener = newListener
            stateLock.unlock()
            newListener.start(queue: listenerQueue)
            _ = semaphore.wait(timeout: .now() + 1.5)
        } catch {
            return 0
        }

        stateLock.lock()
        let finalPort = boundPort != 0 ? boundPort : startedPort
        stateLock.unlock()
        return finalPort
    }

    public func proxyURL(for originalUrl: String, isManifest: Bool? = nil) -> URL? {
        let port = ensureStarted()
        guard port > 0 else { return URL(string: originalUrl) }
        let encoded = base64UrlEncode(originalUrl)
        let manifestFlag = isManifest ?? originalUrl.lowercased().contains(".m3u8")
        let ext = manifestFlag ? "index.m3u8" : inferFileExtension(from: originalUrl)
        return URL(string: "http://127.0.0.1:\(port)/proxy/\(ext)?u=\(encoded)&m=\(manifestFlag ? "1" : "0")")
    }

    /// 静默预加载下一集首段切片到 DiskMediaCache（总上限 3MB，避免争抢当前集带宽）
    public func prefetchEpisode(urlString: String) async {
        guard !urlString.isEmpty else { return }
        if urlString.lowercased().contains(".m3u8") {
            guard let (mediaPlaylist, baseURL) = await fetchResolvedMediaPlaylist(urlString: urlString) else {
                return
            }
            let segments = M3u8AdFilter.extractInitialSegments(from: mediaPlaylist, baseURL: baseURL, limit: 2)
            var budget = 3 * 1024 * 1024
            for segUrl in segments {
                if Task.isCancelled || budget <= 0 { break }
                if DiskMediaCache.shared.contains(key: segUrl) { continue }
                if let url = URL(string: segUrl) {
                    var req = URLRequest(url: url)
                    req.setValue(CmsRepository.mobileUserAgent, forHTTPHeaderField: "User-Agent")
                    if let (data, resp) = try? await session.data(for: req),
                       let http = resp as? HTTPURLResponse,
                       (200...299).contains(http.statusCode) {
                        DiskMediaCache.shared.store(data, forKey: segUrl)
                        budget -= data.count
                    }
                }
            }
        } else if let url = URL(string: urlString), !DiskMediaCache.shared.contains(key: "head_\(urlString)") {
            var req = URLRequest(url: url)
            req.setValue(CmsRepository.mobileUserAgent, forHTTPHeaderField: "User-Agent")
            req.setValue("bytes=0-1572863", forHTTPHeaderField: "Range")
            if let (data, resp) = try? await session.data(for: req),
               let http = resp as? HTTPURLResponse,
               (200...299).contains(http.statusCode) {
                DiskMediaCache.shared.store(data, forKey: "head_\(urlString)")
            }
        }
    }

    private func fetchResolvedMediaPlaylist(urlString: String) async -> (String, URL)? {
        guard let first = await fetchText(urlString: urlString) else { return nil }
        if !first.0.contains("#EXT-X-STREAM-INF") {
            return first
        }
        let qualities = M3u8AdFilter.extractQualityOptions(from: first.0, baseURL: first.1)
        guard let targetUrl = qualities.first?.variantUrl else { return nil }
        return await fetchText(urlString: targetUrl)
    }

    private func fetchText(urlString: String) async -> (String, URL)? {
        guard let url = URL(string: urlString) else { return nil }
        var req = URLRequest(url: url)
        req.setValue(CmsRepository.mobileUserAgent, forHTTPHeaderField: "User-Agent")
        guard let (data, resp) = try? await session.data(for: req),
              let http = resp as? HTTPURLResponse,
              (200...299).contains(http.statusCode),
              let text = String(data: data, encoding: .utf8),
              let finalUrl = resp.url else {
            return nil
        }
        return (text, finalUrl)
    }

    // MARK: - Connection Handling

    private func handleConnection(_ connection: NWConnection) {
        connection.start(queue: listenerQueue)
        receiveRequestHeaders(connection: connection, buffer: Data())
    }

    private func receiveRequestHeaders(connection: NWConnection, buffer: Data) {
        connection.receive(minimumIncompleteLength: 1, maximumLength: 16384) { [weak self] data, _, isComplete, error in
            guard let self else {
                connection.cancel()
                return
            }
            if error != nil {
                connection.cancel()
                return
            }
            var nextBuffer = buffer
            if let data { nextBuffer.append(data) }

            let separator = Data("\r\n\r\n".utf8)
            if let range = nextBuffer.range(of: separator) {
                let headerData = nextBuffer[..<range.lowerBound]
                let headerStr = String(data: headerData, encoding: .utf8) ?? ""
                Task.detached(priority: .userInitiated) {
                    await self.processHttpRequest(headerStr, connection: connection)
                }
            } else if isComplete || nextBuffer.count > 32768 {
                connection.cancel()
            } else {
                self.receiveRequestHeaders(connection: connection, buffer: nextBuffer)
            }
        }
    }

    private func processHttpRequest(_ rawHeader: String, connection: NWConnection) async {
        let lines = rawHeader.components(separatedBy: "\r\n")
        guard let requestLine = lines.first else {
            sendError(connection: connection, status: "400 Bad Request")
            return
        }
        let parts = requestLine.split(separator: " ")
        guard parts.count >= 2 else {
            sendError(connection: connection, status: "400 Bad Request")
            return
        }
        let method = String(parts[0]).uppercased()
        let pathAndQuery = String(parts[1])

        var headers: [String: String] = [:]
        for line in lines.dropFirst() {
            if let colon = line.firstIndex(of: ":") {
                let k = String(line[..<colon]).trimmingCharacters(in: .whitespaces).lowercased()
                let v = String(line[line.index(after: colon)...]).trimmingCharacters(in: .whitespaces)
                headers[k] = v
            }
        }

        guard let components = URLComponents(string: "http://127.0.0.1\(pathAndQuery)"),
              let encodedUrl = components.queryItems?.first(where: { $0.name == "u" })?.value,
              let targetUrlStr = base64UrlDecode(encodedUrl),
              let targetUrl = URL(string: targetUrlStr) else {
            sendError(connection: connection, status: "400 Bad Request")
            return
        }

        let isManifest = components.queryItems?.first(where: { $0.name == "m" })?.value == "1"
            || targetUrlStr.lowercased().contains(".m3u8")

        if isManifest {
            await serveManifest(targetUrl: targetUrl, originalUrl: targetUrlStr, method: method, connection: connection)
        } else {
            await serveMedia(
                targetUrl: targetUrl,
                originalUrl: targetUrlStr,
                method: method,
                rangeHeader: headers["range"],
                connection: connection
            )
        }
    }

    private func serveManifest(
        targetUrl: URL,
        originalUrl: String,
        method: String,
        connection: NWConnection
    ) async {
        var req = URLRequest(url: targetUrl)
        req.httpMethod = method == "HEAD" ? "GET" : method
        req.setValue(CmsRepository.mobileUserAgent, forHTTPHeaderField: "User-Agent")
        req.setValue("*/*", forHTTPHeaderField: "Accept")

        do {
            let (data, resp) = try await session.data(for: req)
            guard let http = resp as? HTTPURLResponse else {
                sendError(connection: connection, status: "502 Bad Gateway")
                return
            }
            guard (200...299).contains(http.statusCode) else {
                sendError(connection: connection, status: "\(http.statusCode) Upstream Error")
                return
            }

            let rawText = String(data: data, encoding: .utf8) ?? String(decoding: data, as: UTF8.self)
            let finalBaseUrl = resp.url ?? targetUrl

            // Master Playlist：提取全部 ABR 清晰度选项回传给播放引擎
            if rawText.contains("#EXT-X-STREAM-INF") {
                let options = M3u8AdFilter.extractQualityOptions(from: rawText, baseURL: finalBaseUrl)
                if !options.isEmpty {
                    stateLock.lock()
                    discoveredQualities[originalUrl] = options
                    let cb = onQualitiesDiscovered
                    stateLock.unlock()
                    cb?(originalUrl, options)
                }
            }

            let filtered = isAdFilterEnabled() ? M3u8AdFilter.filterM3u8Playlist(rawText) : rawText
            let rewritten = M3u8AdFilter.rewritePlaylist(filtered, baseURL: finalBaseUrl) { [weak self] absUrl, childIsManifest in
                self?.proxyURL(for: absUrl, isManifest: childIsManifest)?.absoluteString
            }

            let outData = Data(rewritten.utf8)
            sendResponse(
                connection: connection,
                status: "200 OK",
                contentType: "application/vnd.apple.mpegurl",
                body: method == "HEAD" ? Data() : outData,
                contentLengthOverride: outData.count
            )
        } catch {
            sendError(connection: connection, status: "502 Bad Gateway")
        }
    }

    private func serveMedia(
        targetUrl: URL,
        originalUrl: String,
        method: String,
        rangeHeader: String?,
        connection: NWConnection
    ) async {
        // 1) 优先查本地 256MB LRU 磁盘缓存（适用于全部 .ts/.m4s 切片与中小体积媒体）
        if let cached = DiskMediaCache.shared.read(forKey: originalUrl) {
            sendMediaData(
                cached,
                contentType: inferContentType(from: originalUrl),
                method: method,
                rangeHeader: rangeHeader,
                connection: connection
            )
            return
        }

        // 2) 若命中 MP4 头部预热缓存且请求落在前 1.5MB 范围内，直接返回
        if let rangeHeader,
           let parsed = parseByteRange(rangeHeader, totalLength: nil),
           let end = parsed.end,
           end < 1_572_864,
           let headCached = DiskMediaCache.shared.read(forKey: "head_\(originalUrl)"),
           end < headCached.count {
            let slice = headCached.subdata(in: parsed.start..<(end + 1))
            sendResponse(
                connection: connection,
                status: "206 Partial Content",
                contentType: inferContentType(from: originalUrl),
                extraHeaders: [
                    "Accept-Ranges": "bytes",
                    "Content-Range": "bytes \(parsed.start)-\(end)/*"
                ],
                body: method == "HEAD" ? Data() : slice,
                contentLengthOverride: slice.count
            )
            return
        }

        // 3) 缓存未命中：向远端 CDN 回源请求
        var req = URLRequest(url: targetUrl)
        req.httpMethod = method
        req.setValue(CmsRepository.mobileUserAgent, forHTTPHeaderField: "User-Agent")
        req.setValue("*/*", forHTTPHeaderField: "Accept")
        if let rangeHeader {
            req.setValue(rangeHeader, forHTTPHeaderField: "Range")
        }

        do {
            let (data, resp) = try await session.data(for: req)
            guard let http = resp as? HTTPURLResponse else {
                sendError(connection: connection, status: "502 Bad Gateway")
                return
            }
            let contentType = http.value(forHTTPHeaderField: "Content-Type") ?? inferContentType(from: originalUrl)

            if http.statusCode == 200 {
                // 完整分片写盘，后续拖动回看/重进 0ms 命中
                if method == "GET" && rangeHeader == nil && data.count <= 16 * 1024 * 1024 {
                    DiskMediaCache.shared.store(data, forKey: originalUrl)
                }
                sendResponse(
                    connection: connection,
                    status: "200 OK",
                    contentType: contentType,
                    extraHeaders: ["Accept-Ranges": "bytes"],
                    body: method == "HEAD" ? Data() : data,
                    contentLengthOverride: data.count
                )
            } else if http.statusCode == 206 {
                var extra: [String: String] = ["Accept-Ranges": "bytes"]
                if let cr = http.value(forHTTPHeaderField: "Content-Range") {
                    extra["Content-Range"] = cr
                }
                sendResponse(
                    connection: connection,
                    status: "206 Partial Content",
                    contentType: contentType,
                    extraHeaders: extra,
                    body: method == "HEAD" ? Data() : data,
                    contentLengthOverride: data.count
                )
            } else {
                sendError(connection: connection, status: "\(http.statusCode) Upstream Error")
            }
        } catch {
            sendError(connection: connection, status: "502 Bad Gateway")
        }
    }

    private func sendMediaData(
        _ data: Data,
        contentType: String,
        method: String,
        rangeHeader: String?,
        connection: NWConnection
    ) {
        if let rangeHeader, let parsed = parseByteRange(rangeHeader, totalLength: data.count) {
            let start = max(0, min(parsed.start, data.count - 1))
            let end = max(start, min(parsed.end ?? (data.count - 1), data.count - 1))
            let slice = data.subdata(in: start..<(end + 1))
            sendResponse(
                connection: connection,
                status: "206 Partial Content",
                contentType: contentType,
                extraHeaders: [
                    "Accept-Ranges": "bytes",
                    "Content-Range": "bytes \(start)-\(end)/\(data.count)"
                ],
                body: method == "HEAD" ? Data() : slice,
                contentLengthOverride: slice.count
            )
        } else {
            sendResponse(
                connection: connection,
                status: "200 OK",
                contentType: contentType,
                extraHeaders: ["Accept-Ranges": "bytes"],
                body: method == "HEAD" ? Data() : data,
                contentLengthOverride: data.count
            )
        }
    }

    private func sendResponse(
        connection: NWConnection,
        status: String,
        contentType: String,
        extraHeaders: [String: String] = [:],
        body: Data,
        contentLengthOverride: Int? = nil
    ) {
        var headerLines = [
            "HTTP/1.1 \(status)",
            "Content-Type: \(contentType)",
            "Content-Length: \(contentLengthOverride ?? body.count)",
            "Cache-Control: no-store",
            "Connection: close"
        ]
        for (k, v) in extraHeaders {
            headerLines.append("\(k): \(v)")
        }
        var payload = Data((headerLines.joined(separator: "\r\n") + "\r\n\r\n").utf8)
        payload.append(body)
        connection.send(content: payload, completion: .contentProcessed { _ in
            connection.cancel()
        })
    }

    private func sendError(connection: NWConnection, status: String) {
        let body = Data(status.utf8)
        sendResponse(connection: connection, status: status, contentType: "text/plain; charset=utf-8", body: body)
    }

    // MARK: - Helpers

    private func base64UrlEncode(_ string: String) -> String {
        Data(string.utf8)
            .base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }

    private func base64UrlDecode(_ encoded: String) -> String? {
        var base64 = encoded
            .replacingOccurrences(of: "-", with: "+")
            .replacingOccurrences(of: "_", with: "/")
        let remainder = base64.count % 4
        if remainder > 0 {
            base64 += String(repeating: "=", count: 4 - remainder)
        }
        guard let data = Data(base64Encoded: base64) else { return nil }
        return String(data: data, encoding: .utf8)
    }

    private func inferFileExtension(from urlString: String) -> String {
        let clean = urlString.components(separatedBy: "?").first?.lowercased() ?? ""
        if clean.hasSuffix(".mp4") { return "video.mp4" }
        if clean.hasSuffix(".m4s") { return "seg.m4s" }
        if clean.hasSuffix(".key") { return "enc.key" }
        if clean.hasSuffix(".aac") { return "audio.aac" }
        return "seg.ts"
    }

    private func inferContentType(from urlString: String) -> String {
        let clean = urlString.components(separatedBy: "?").first?.lowercased() ?? ""
        if clean.hasSuffix(".mp4") || clean.hasSuffix(".m4s") { return "video/mp4" }
        if clean.hasSuffix(".ts") { return "video/mp2t" }
        if clean.hasSuffix(".aac") { return "audio/aac" }
        return "application/octet-stream"
    }

    private func parseByteRange(_ header: String, totalLength: Int?) -> (start: Int, end: Int?)? {
        let clean = header.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard clean.hasPrefix("bytes=") else { return nil }
        let spec = clean.dropFirst("bytes=".count).split(separator: ",").first.map(String.init) ?? ""
        let parts = spec.split(separator: "-", omittingEmptySubsequences: false).map(String.init)
        guard parts.count == 2 else { return nil }
        if parts[0].isEmpty, let suffixLen = Int(parts[1]), let totalLength, totalLength > 0 {
            return (max(0, totalLength - suffixLen), totalLength - 1)
        }
        guard let start = Int(parts[0]) else { return nil }
        let end = Int(parts[1])
        return (start, end)
    }
}
