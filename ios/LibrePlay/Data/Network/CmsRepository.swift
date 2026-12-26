import Foundation

public enum CmsNetworkError: LocalizedError {
    case invalidUrl
    case httpStatus(Int)
    case emptyDetail

    public var errorDescription: String? {
        switch self {
        case .invalidUrl: return "无效的接口地址"
        case .httpStatus(let code): return "HTTP \(code)"
        case .emptyDetail: return "详情返回为空"
        }
    }
}

public final class CmsRepository {
    public static let mobileUserAgent =
        "Mozilla/5.0 (iPhone; CPU iPhone OS 19_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/19.0 Mobile/15E148 Safari/604.1"

    private let session: URLSession
    private let decoder = JSONDecoder()

    private let cacheLock = NSLock()
    private var categoryCache: [String: [CmsClass]] = [:]

    private let parentOnlyNames: Set<String> = [
        "电影", "电影片", "连续剧", "电视剧", "综艺", "综艺片", "动漫", "动漫片", "资讯"
    ]
    private let hiddenCategoryKeywords = ["伦理", "福利", "公告", "头条", "里番", "色情"]

    public init() {
        let config = URLSessionConfiguration.default
        config.timeoutIntervalForRequest = 8
        config.timeoutIntervalForResource = 12
        config.httpMaximumConnectionsPerHost = 12
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        config.httpAdditionalHeaders = [
            "User-Agent": Self.mobileUserAgent,
            "Accept": "application/json, text/plain, */*"
        ]
        self.session = URLSession(configuration: config)
    }

    private func cachedCategories(for sourceId: String) -> [CmsClass]? {
        cacheLock.lock()
        defer { cacheLock.unlock() }
        return categoryCache[sourceId]
    }

    private func storeCategories(_ categories: [CmsClass], for sourceId: String) {
        cacheLock.lock()
        defer { cacheLock.unlock() }
        categoryCache[sourceId] = categories
    }

    private func mapVod(_ dto: CmsVodDto, source: VideoSource, latencyMs: Int64?) -> VodItem {
        VodItem(
            sourceId: source.id,
            sourceName: source.name,
            vodId: dto.vodId,
            vodName: dto.vodName.isEmpty ? "未命名影片" : dto.vodName,
            vodPic: dto.vodPic.trimmingCharacters(in: .whitespacesAndNewlines),
            vodRemarks: dto.vodRemarks.trimmingCharacters(in: .whitespacesAndNewlines),
            typeName: dto.typeName.trimmingCharacters(in: .whitespacesAndNewlines),
            vodYear: dto.vodYear.trimmingCharacters(in: .whitespacesAndNewlines),
            vodArea: dto.vodArea.trimmingCharacters(in: .whitespacesAndNewlines),
            vodScore: normalizeScore(dto.vodScore),
            vodActor: dto.vodActor.trimmingCharacters(in: .whitespacesAndNewlines),
            vodDirector: dto.vodDirector.trimmingCharacters(in: .whitespacesAndNewlines),
            vodContent: CmsParser.stripHtml(dto.vodContent),
            vodPlayFrom: dto.vodPlayFrom,
            vodPlayUrl: dto.vodPlayUrl,
            routes: CmsParser.parsePlayRoutes(vodPlayFrom: dto.vodPlayFrom, vodPlayUrl: dto.vodPlayUrl),
            latencyMs: latencyMs
        )
    }

    private func executeGet(urlString: String) async throws -> (Data, Int64) {
        guard let url = URL(string: urlString) else {
            throw CmsNetworkError.invalidUrl
        }
        var req = URLRequest(url: url)
        req.setValue(Self.mobileUserAgent, forHTTPHeaderField: "User-Agent")
        req.setValue("application/json, text/plain, */*", forHTTPHeaderField: "Accept")
        let start = Date()
        let (data, response) = try await session.data(for: req)
        let elapsed = Int64(Date().timeIntervalSince(start) * 1000)
        if let http = response as? HTTPURLResponse, !(200...299).contains(http.statusCode) {
            throw CmsNetworkError.httpStatus(http.statusCode)
        }
        return (data, max(1, elapsed))
    }

    internal func formatCategories(_ raw: [CmsClass]) -> [CmsClass] {
        var seen = Set<String>()
        let valid = raw.filter { cat in
            let id = cat.typeId.trimmingCharacters(in: .whitespacesAndNewlines)
            let name = cat.typeName.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !id.isEmpty, !name.isEmpty else { return false }
            return seen.insert(id).inserted
        }
        if valid.isEmpty { return [CmsClass(typeId: "", typeName: "最新")] }

        let parentIds = Set(
            valid
                .map { $0.typePid.trimmingCharacters(in: .whitespacesAndNewlines) }
                .filter { !$0.isEmpty && $0 != "0" }
        )

        let leaves: [CmsClass]
        if !parentIds.isEmpty {
            leaves = valid.filter { !parentIds.contains($0.typeId) }
        } else if valid.count > 12 {
            leaves = valid.filter { !parentOnlyNames.contains($0.typeName.trimmingCharacters(in: .whitespacesAndNewlines)) }
        } else {
            leaves = valid
        }

        let filtered = leaves.filter { cat in
            !hiddenCategoryKeywords.contains { kw in cat.typeName.contains(kw) }
        }
        let clean = Array((filtered.isEmpty ? valid : filtered).prefix(24))
        return [CmsClass(typeId: "", typeName: "最新")] + clean
    }

    private func fetchCategoriesIfNeeded(source: VideoSource) async -> [CmsClass] {
        if let cached = cachedCategories(for: source.id) {
            return cached
        }
        let base = source.apiUrl.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        if let (data, _) = try? await executeGet(urlString: "\(base)?ac=list&pg=1"),
           let dto = try? decoder.decode(CmsResponseDto.self, from: data) {
            let formatted = formatCategories(dto.categories)
            if formatted.count > 1 {
                storeCategories(formatted, for: source.id)
                return formatted
            }
        }
        return [CmsClass(typeId: "", typeName: "最新")]
    }

    public func fetchVodList(
        source: VideoSource,
        typeId: String = "",
        page: Int = 1
    ) async -> Result<([VodItem], [CmsClass]), Error> {
        if source.isMock || source.id == DemoMockSource.sourceId {
            return .success((DemoMockSource.getList(typeId: typeId, page: page), DemoMockSource.categories))
        }

        let base = source.apiUrl.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        var url = "\(base)?ac=videolist&pg=\(page)"
        if !typeId.isEmpty {
            url += "&t=\(typeId)"
        }

        do {
            let shouldPrefetchCats = (page == 1 && cachedCategories(for: source.id) == nil)
            async let vodResult = executeGet(urlString: url)
            async let catResult: [CmsClass]? = shouldPrefetchCats ? fetchCategoriesIfNeeded(source: source) : nil

            let (data, latency) = try await vodResult
            let dto = try decoder.decode(CmsResponseDto.self, from: data)

            let cats: [CmsClass]
            if !dto.categories.isEmpty {
                let formatted = formatCategories(dto.categories)
                storeCategories(formatted, for: source.id)
                cats = formatted
            } else if let fetchedCats = await catResult {
                cats = fetchedCats
            } else {
                cats = cachedCategories(for: source.id) ?? [CmsClass(typeId: "", typeName: "最新")]
            }

            let items = dto.list.map { mapVod($0, source: source, latencyMs: latency) }
            return .success((items, cats))
        } catch {
            return .failure(error)
        }
    }

    /// 客户端相关性分级（过滤掉部分 CMS 源忽略 wd= 参数返回的无关影片）
    public func computeRelevanceRank(item: VodItem, queryLower: String, tokens: [String]) -> Int? {
        let nameLower = item.vodName.lowercased()
        let actorLower = item.vodActor.lowercased()
        let directorLower = item.vodDirector.lowercased()
        let typeLower = item.typeName.lowercased()
        let remarksLower = item.vodRemarks.lowercased()
        let contentLower = item.vodContent.lowercased()

        if nameLower == queryLower { return 0 }
        if nameLower.hasPrefix(queryLower) { return 1 }
        if nameLower.contains(queryLower) { return 2 }
        if !tokens.isEmpty && tokens.allSatisfy({ nameLower.contains($0) }) { return 3 }
        if !tokens.isEmpty && tokens.contains(where: { nameLower.contains($0) }) { return 4 }
        if !tokens.isEmpty && tokens.allSatisfy({
            actorLower.contains($0) || directorLower.contains($0)
                || typeLower.contains($0) || remarksLower.contains($0)
        }) {
            return 5
        }
        if !tokens.isEmpty && tokens.allSatisfy({ contentLower.contains($0) }) { return 6 }
        return nil
    }

    public func searchAllSources(
        sources: [VideoSource],
        keyword: String,
        onBatch: @escaping @Sendable ([VodItem], Int, Int, Int) async -> Void
    ) async -> [VodItem] {
        let q = keyword.trimmingCharacters(in: .whitespacesAndNewlines)
        let enabled = sources.filter { $0.enabled }
        guard !q.isEmpty, !enabled.isEmpty else { return [] }

        let encoded = q.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? q
        let qLower = q.lowercased()
        let tokens = qLower.components(separatedBy: .whitespacesAndNewlines).filter { !$0.isEmpty }
        let total = enabled.count

        var accumulated: [(Int, VodItem)] = []
        var completed = 0
        var failed = 0

        func sortedSnapshot() -> [VodItem] {
            accumulated
                .sorted { lhs, rhs in
                    if lhs.0 != rhs.0 { return lhs.0 < rhs.0 }
                    return (lhs.1.latencyMs ?? Int64.max) < (rhs.1.latencyMs ?? Int64.max)
                }
                .map { $0.1 }
        }

        await withTaskGroup(of: Result<[VodItem], Error>.self) { group in
            for source in enabled {
                group.addTask { [self] in
                    do {
                        if source.isMock || source.id == DemoMockSource.sourceId {
                            return .success(DemoMockSource.search(q))
                        }
                        let base = source.apiUrl.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
                        let (data, latency) = try await self.executeGet(urlString: "\(base)?ac=videolist&wd=\(encoded)")
                        let dto = try self.decoder.decode(CmsResponseDto.self, from: data)
                        return .success(dto.list.map { self.mapVod($0, source: source, latencyMs: latency) })
                    } catch {
                        return .failure(error)
                    }
                }
            }

            for await result in group {
                switch result {
                case .success(let rawItems):
                    let matched = rawItems.compactMap { item -> (Int, VodItem)? in
                        guard let rank = computeRelevanceRank(item: item, queryLower: qLower, tokens: tokens) else {
                            return nil
                        }
                        return (rank, item)
                    }
                    accumulated.append(contentsOf: matched)
                    completed += 1
                    await onBatch(sortedSnapshot(), completed, failed, total)
                case .failure:
                    failed += 1
                    await onBatch(sortedSnapshot(), completed, failed, total)
                }
            }
        }

        return sortedSnapshot()
    }

    public func fetchDetail(source: VideoSource, vodId: String) async -> Result<VodItem, Error> {
        if source.isMock || source.id == DemoMockSource.sourceId {
            if let item = DemoMockSource.getDetail(vodId: vodId) {
                return .success(item)
            }
            return .failure(CmsNetworkError.emptyDetail)
        }
        do {
            let base = source.apiUrl.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
            let (data, latency) = try await executeGet(urlString: "\(base)?ac=detail&ids=\(vodId)")
            let dto = try decoder.decode(CmsResponseDto.self, from: data)
            guard let first = dto.list.first else {
                return .failure(CmsNetworkError.emptyDetail)
            }
            return .success(mapVod(first, source: source, latencyMs: latency))
        } catch {
            return .failure(error)
        }
    }

    public func pingSource(_ source: VideoSource) async -> Int64? {
        if source.isMock || source.id == DemoMockSource.sourceId { return 24 }
        let base = source.apiUrl.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        return try? await executeGet(urlString: "\(base)?ac=list&pg=1").1
    }
}
