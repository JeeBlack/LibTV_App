import Foundation

/// 与 Android 端完全一致的 M3U8 插播广告智能过滤器 + Master Playlist ABR 清晰度解析与代理重写器
public enum M3u8AdFilter {

    private static let adPathRegex = try? NSRegularExpression(
        pattern: "(?i)(/ad/|/ads/|adjump|advert|guanggao|promo[_-]?ad|sponsor)",
        options: []
    )

    private static let uriAttrRegex = try? NSRegularExpression(
        pattern: #"URI="([^"]+)""#,
        options: []
    )

    private struct SegmentBlock {
        var lines: [String] = []
        var durationSec: Double = 0
        var uris: [String] = []
        var hasExplicitAdUri: Bool = false
    }

    public static func filterM3u8Playlist(_ playlist: String) -> String {
        guard playlist.contains("#EXTINF:"),
              playlist.contains("#EXT-X-DISCONTINUITY"),
              !playlist.contains("#EXT-X-STREAM-INF") else {
            return playlist
        }

        let lines = playlist.components(separatedBy: .newlines)
        var headerLines: [String] = []
        var footerLines: [String] = []
        var blocks: [SegmentBlock] = []
        var currentIndex: Int?
        var inBody = false

        for rawLine in lines {
            let line = rawLine.trimmingCharacters(in: .whitespacesAndNewlines)
            if line == "#EXT-X-ENDLIST" {
                footerLines.append(rawLine)
                continue
            }

            if !inBody {
                if line.hasPrefix("#EXTINF:") || line.hasPrefix("#EXT-X-DISCONTINUITY") || line.hasPrefix("#EXT-X-KEY") {
                    inBody = true
                    blocks.append(SegmentBlock())
                    currentIndex = blocks.count - 1
                } else {
                    headerLines.append(rawLine)
                    continue
                }
            }

            if line == "#EXT-X-DISCONTINUITY" {
                blocks.append(SegmentBlock())
                currentIndex = blocks.count - 1
                continue
            }

            if currentIndex == nil {
                blocks.append(SegmentBlock())
                currentIndex = blocks.count - 1
            }
            guard let idx = currentIndex else { continue }

            blocks[idx].lines.append(rawLine)

            if line.hasPrefix("#EXTINF:") {
                let durStr = line
                    .dropFirst("#EXTINF:".count)
                    .split(separator: ",", maxSplits: 1)
                    .first
                    .map { String($0).trimmingCharacters(in: .whitespacesAndNewlines) } ?? ""
                blocks[idx].durationSec += Double(durStr) ?? 0
            } else if !line.isEmpty && !line.hasPrefix("#") {
                blocks[idx].uris.append(line)
                if let regex = adPathRegex {
                    let range = NSRange(line.startIndex..., in: line)
                    if regex.firstMatch(in: line, options: [], range: range) != nil {
                        blocks[idx].hasExplicitAdUri = true
                    }
                }
            }
        }

        let nonEmptyBlocks = blocks.filter { !$0.uris.isEmpty }
        guard nonEmptyBlocks.count > 1 else { return playlist }

        guard let mainIdx = nonEmptyBlocks.indices.max(by: { nonEmptyBlocks[$0].durationSec < nonEmptyBlocks[$1].durationSec }) else {
            return playlist
        }
        let mainBlock = nonEmptyBlocks[mainIdx]
        let mainPrefix = extractUriPrefix(mainBlock.uris.first ?? "")

        var keptBlocks: [SegmentBlock] = []
        for (idx, block) in nonEmptyBlocks.enumerated() {
            if idx == mainIdx {
                keptBlocks.append(block)
                continue
            }
            if block.hasExplicitAdUri { continue }

            let blockPrefix = extractUriPrefix(block.uris.first ?? "")
            let isDifferentOriginOrDir = !mainPrefix.isEmpty && !blockPrefix.isEmpty && blockPrefix != mainPrefix
            let isShortInterstitial = block.durationSec >= 1.0 && block.durationSec <= 45.0
                && isDifferentOriginOrDir
                && (idx > 0 || mainBlock.durationSec > 180.0)

            if !isShortInterstitial {
                keptBlocks.append(block)
            }
        }

        guard !keptBlocks.isEmpty, keptBlocks.count != nonEmptyBlocks.count else {
            return playlist
        }

        var output: [String] = []
        output.append(contentsOf: headerLines)
        for (idx, block) in keptBlocks.enumerated() {
            if idx > 0 { output.append("#EXT-X-DISCONTINUITY") }
            output.append(contentsOf: block.lines)
        }
        output.append(contentsOf: footerLines)
        return output.joined(separator: "\n")
    }

    /// 从 HLS Master Playlist 提取多码率清晰度档位（按分辨率降序去重）
    public static func extractQualityOptions(from playlist: String, baseURL: URL) -> [VideoQualityOption] {
        guard playlist.contains("#EXT-X-STREAM-INF") else { return [] }
        let lines = playlist.components(separatedBy: .newlines)
        var bestByLabel: [String: VideoQualityOption] = [:]

        for i in lines.indices {
            let line = lines[i].trimmingCharacters(in: .whitespacesAndNewlines)
            guard line.hasPrefix("#EXT-X-STREAM-INF:") else { continue }
            guard let nextUri = lines[(i + 1)...]
                .map({ $0.trimmingCharacters(in: .whitespacesAndNewlines) })
                .first(where: { !$0.isEmpty && !$0.hasPrefix("#") }),
                  let resolved = URL(string: nextUri, relativeTo: baseURL)?.absoluteURL.absoluteString else {
                continue
            }

            let bandwidth = extractIntAttribute(named: "BANDWIDTH", from: line) ?? 0
            let (width, height) = extractResolution(from: line)
            let label = resolutionLabel(width: width, height: height)
            guard !label.isEmpty else { continue }
            let rank = max(width, height)

            let candidate = VideoQualityOption(
                label: label,
                rank: rank,
                bandwidth: bandwidth,
                variantUrl: resolved
            )
            if let existing = bestByLabel[label] {
                if candidate.bandwidth > existing.bandwidth {
                    bestByLabel[label] = candidate
                }
            } else {
                bestByLabel[label] = candidate
            }
        }

        return bestByLabel.values.sorted { lhs, rhs in
            if lhs.rank != rhs.rank { return lhs.rank > rhs.rank }
            return lhs.bandwidth > rhs.bandwidth
        }
    }

    /// 提取媒体列表中的前 N 个切片 URL，用于下一集静默预热
    public static func extractInitialSegments(from playlist: String, baseURL: URL, limit: Int = 2) -> [String] {
        var result: [String] = []
        var expectUri = false
        for rawLine in playlist.components(separatedBy: .newlines) {
            let line = rawLine.trimmingCharacters(in: .whitespacesAndNewlines)
            if line.isEmpty { continue }
            if line.hasPrefix("#EXTINF:") {
                expectUri = true
            } else if expectUri && !line.hasPrefix("#") {
                expectUri = false
                if let resolved = URL(string: line, relativeTo: baseURL)?.absoluteURL.absoluteString {
                    result.append(resolved)
                    if result.count >= limit { break }
                }
            }
        }
        return result
    }

    /// 将播放列表中的所有分片、子清单与 URI="..."（#EXT-X-KEY / #EXT-X-MAP / #EXT-X-MEDIA）改写为环回代理地址
    public static func rewritePlaylist(
        _ playlist: String,
        baseURL: URL,
        proxyURLBuilder: (String, Bool) -> String?
    ) -> String {
        let lines = playlist.components(separatedBy: .newlines)
        var rewritten: [String] = []
        rewritten.reserveCapacity(lines.count)
        var nextLineIsVariant = false

        for rawLine in lines {
            let trimmed = rawLine.trimmingCharacters(in: .whitespacesAndNewlines)
            if trimmed.isEmpty {
                rewritten.append(rawLine)
                continue
            }

            if trimmed.hasPrefix("#") {
                if trimmed.hasPrefix("#EXT-X-STREAM-INF") {
                    nextLineIsVariant = true
                }
                if trimmed.contains("URI=\""), let regex = uriAttrRegex {
                    let isMediaPlaylistAttr = trimmed.hasPrefix("#EXT-X-MEDIA")
                    var modified = rawLine
                    let matches = regex.matches(in: rawLine, options: [], range: NSRange(rawLine.startIndex..., in: rawLine))
                    for match in matches.reversed() {
                        guard match.numberOfRanges >= 2,
                              let uriRange = Range(match.range(at: 1), in: rawLine) else { continue }
                        let rawUri = String(rawLine[uriRange])
                        if let abs = URL(string: rawUri, relativeTo: baseURL)?.absoluteURL.absoluteString,
                           let proxied = proxyURLBuilder(abs, isMediaPlaylistAttr || abs.lowercased().contains(".m3u8")) {
                            modified.replaceSubrange(uriRange, with: proxied)
                        }
                    }
                    rewritten.append(modified)
                } else {
                    rewritten.append(rawLine)
                }
            } else {
                let isManifest = nextLineIsVariant || trimmed.lowercased().contains(".m3u8")
                nextLineIsVariant = false
                if let abs = URL(string: trimmed, relativeTo: baseURL)?.absoluteURL.absoluteString,
                   let proxied = proxyURLBuilder(abs, isManifest) {
                    rewritten.append(proxied)
                } else {
                    rewritten.append(rawLine)
                }
            }
        }

        return rewritten.joined(separator: "\n")
    }

    private static func extractUriPrefix(_ uri: String) -> String {
        let clean = uri.components(separatedBy: "?").first?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        guard let slash = clean.lastIndex(of: "/") else { return "" }
        return String(clean[..<slash])
    }

    private static func extractIntAttribute(named key: String, from line: String) -> Int? {
        guard let range = line.range(of: "\(key)=") else { return nil }
        let suffix = line[range.upperBound...]
        let token = suffix.prefix { $0.isNumber }
        return Int(token)
    }

    private static func extractResolution(from line: String) -> (Int, Int) {
        guard let range = line.range(of: "RESOLUTION=") else { return (0, 0) }
        let suffix = line[range.upperBound...]
        let token = suffix.prefix { $0.isNumber || $0 == "x" || $0 == "X" }
        let parts = token.lowercased().split(separator: "x")
        guard parts.count == 2, let w = Int(parts[0]), let h = Int(parts[1]) else {
            return (0, 0)
        }
        return (w, h)
    }
}
