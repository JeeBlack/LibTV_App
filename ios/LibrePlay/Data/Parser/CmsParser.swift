import Foundation

public enum CmsParseError: LocalizedError {
    case invalidRoot
    case emptySources

    public var errorDescription: String? {
        switch self {
        case .invalidRoot: return "无法识别的 JSON 根结构"
        case .emptySources: return "未解析到包含有效 http/https api 地址的数据源"
        }
    }
}

public enum CmsParser {

    public static func isDirectStream(_ url: String) -> Bool {
        let lower = url.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return lower.contains(".m3u8") || lower.contains(".mp4")
    }

    private static func isHtmlLink(_ url: String) -> Bool {
        let lower = url.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return lower.contains(".html") || lower.contains(".htm")
    }

    private static func isHttpUrl(_ url: String) -> Bool {
        let lower = url.lowercased()
        return lower.hasPrefix("http://") || lower.hasPrefix("https://")
    }

    /// 精准解析苹果 CMS V10 播放串：
    /// 1) vod_play_from 用 $$$ 分隔线路名称
    /// 2) vod_play_url 用 $$$ 分隔线路，内部用 # 分隔集数，每集用 $ 分隔标题和地址
    /// 3) 若无 $ 且以 http 开头则标题记为「正片」
    /// 4) 优先筛选排序包含 .m3u8 / .mp4 的直链线路，纯 .html 网页解析链接排在末尾
    public static func parsePlayRoutes(vodPlayFrom: String?, vodPlayUrl: String?) -> [PlayRoute] {
        guard let rawPlayUrl = vodPlayUrl,
              !rawPlayUrl.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            return []
        }

        let routeNames = (vodPlayFrom ?? "")
            .components(separatedBy: "$$$")
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
        let routeGroups = rawPlayUrl
            .components(separatedBy: "$$$")
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }

        var parsedRoutes: [PlayRoute] = []

        for (index, group) in routeGroups.enumerated() {
            if group.isEmpty { continue }
            var episodes: [PlayEpisode] = []

            let rawEpisodes = group
                .components(separatedBy: "#")
                .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
                .filter { !$0.isEmpty }

            for rawEp in rawEpisodes {
                if let dollarIdx = rawEp.firstIndex(of: "$") {
                    let rawTitle = String(rawEp[..<dollarIdx]).trimmingCharacters(in: .whitespacesAndNewlines)
                    let title = rawTitle.isEmpty ? "第\(episodes.count + 1)集" : rawTitle
                    let url = String(rawEp[rawEp.index(after: dollarIdx)...])
                        .trimmingCharacters(in: .whitespacesAndNewlines)
                    if isHttpUrl(url) {
                        episodes.append(
                            PlayEpisode(title: title, url: url, isDirectStream: isDirectStream(url))
                        )
                    }
                } else if isHttpUrl(rawEp) {
                    episodes.append(
                        PlayEpisode(title: "正片", url: rawEp, isDirectStream: isDirectStream(rawEp))
                    )
                }
            }

            if episodes.isEmpty { continue }

            let hasDirect = episodes.contains { $0.isDirectStream }
            let allHtml = episodes.allSatisfy { isHtmlLink($0.url) && !$0.isDirectStream }
            let candidateName = index < routeNames.count ? routeNames[index] : ""
            let routeName = candidateName.isEmpty ? "线路 \(index + 1)" : candidateName

            let orderedEpisodes: [PlayEpisode] = hasDirect
                ? episodes.filter { $0.isDirectStream } + episodes.filter { !$0.isDirectStream }
                : episodes

            parsedRoutes.append(
                PlayRoute(
                    name: routeName,
                    episodes: orderedEpisodes,
                    isDirectStream: hasDirect && !allHtml
                )
            )
        }

        // 稳定排序：直链线路优先排列
        return parsedRoutes.filter { $0.isDirectStream } + parsedRoutes.filter { !$0.isDirectStream }
    }

    public static func stripHtml(_ raw: String?) -> String {
        guard let raw, !raw.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            return ""
        }
        var text = raw
        if let brRegex = try? NSRegularExpression(pattern: "(?i)<br\\s*/?>|</p>", options: []) {
            text = brRegex.stringByReplacingMatches(
                in: text,
                options: [],
                range: NSRange(text.startIndex..., in: text),
                withTemplate: "\n"
            )
        }
        if let tagRegex = try? NSRegularExpression(pattern: "<[^>]*>", options: []) {
            text = tagRegex.stringByReplacingMatches(
                in: text,
                options: [],
                range: NSRange(text.startIndex..., in: text),
                withTemplate: ""
            )
        }
        text = text
            .replacingOccurrences(of: "&nbsp;", with: " ")
            .replacingOccurrences(of: "&amp;", with: "&")
            .replacingOccurrences(of: "&lt;", with: "<")
            .replacingOccurrences(of: "&gt;", with: ">")
            .replacingOccurrences(of: "&quot;", with: "\"")

        if let nlRegex = try? NSRegularExpression(pattern: "\n{3,}", options: []) {
            text = nlRegex.stringByReplacingMatches(
                in: text,
                options: [],
                range: NSRange(text.startIndex..., in: text),
                withTemplate: "\n\n"
            )
        }
        return text.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    /// 批量解析 JSON 订阅源，兼容与 Android 端完全一致的 4 种结构：
    /// - [{"name":"站点A","api":"https://..."}]
    /// - [{"name":"站点A","url":"https://..."}] / apiUrl
    /// - {"sites":[{"name":"...","api":"..."}]}
    /// - {"api_site":{"key":{"name":"...","api":"..."}}}
    public static func parseBatchSourcesJson(_ rawJson: String) -> Result<[VideoSource], Error> {
        let trimmed = rawJson.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let data = trimmed.data(using: .utf8) else {
            return .failure(CmsParseError.invalidRoot)
        }
        do {
            let root = try JSONSerialization.jsonObject(with: data, options: [])
            var objects: [[String: Any]] = []

            if let arr = root as? [Any] {
                for item in arr {
                    if let dict = item as? [String: Any] {
                        objects.append(dict)
                    }
                }
            } else if let dict = root as? [String: Any] {
                if let sites = dict["sites"] as? [Any] {
                    for item in sites {
                        if let sub = item as? [String: Any] { objects.append(sub) }
                    }
                } else if let apiSite = dict["api_site"] as? [String: Any] {
                    for value in apiSite.values {
                        if let sub = value as? [String: Any] { objects.append(sub) }
                    }
                } else {
                    objects.append(dict)
                }
            } else {
                return .failure(CmsParseError.invalidRoot)
            }

            var parsed: [VideoSource] = []
            for (idx, obj) in objects.enumerated() {
                let rawName = (obj["name"] as? String)
                    ?? (obj["title"] as? String)
                    ?? "导入源 \(idx + 1)"
                let rawApi = (obj["api"] as? String)
                    ?? (obj["apiUrl"] as? String)
                    ?? (obj["url"] as? String)
                guard let apiStr = rawApi else { continue }
                let cleanUrl = apiStr
                    .trimmingCharacters(in: .whitespacesAndNewlines)
                    .trimmingCharacters(in: CharacterSet(charactersIn: "/"))
                guard isHttpUrl(cleanUrl) else { continue }

                let enabled: Bool = {
                    if let b = obj["enabled"] as? Bool { return b }
                    if let n = obj["enabled"] as? NSNumber { return n.boolValue }
                    return true
                }()

                let shortId = String(UUID().uuidString.prefix(8)).lowercased()
                parsed.append(
                    VideoSource(
                        id: "custom_\(shortId)",
                        name: rawName.trimmingCharacters(in: .whitespacesAndNewlines),
                        apiUrl: cleanUrl,
                        enabled: enabled,
                        isMock: false
                    )
                )
            }

            if parsed.isEmpty {
                return .failure(CmsParseError.emptySources)
            }
            return .success(parsed)
        } catch {
            return .failure(error)
        }
    }
}
