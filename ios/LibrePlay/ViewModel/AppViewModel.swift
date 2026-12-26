import Foundation
import SwiftUI

@MainActor
public final class AppViewModel: ObservableObject {

    private let store: LocalStore
    private let repository: CmsRepository

    @Published public var sources: [VideoSource]
    @Published public var activeSourceId: String
    @Published public var categories: [CmsClass] = [CmsClass(typeId: "", typeName: "最新")]
    @Published public var activeTypeId: String = ""
    @Published public var homeItems: [VodItem] = []
    @Published public var isHomeLoading: Bool = false
    @Published public var isLoadingMore: Bool = false
    @Published public var hasMore: Bool = true
    @Published public var homeError: String?

    @Published public var searchResults: [VodItem] = []
    @Published public var isSearching: Bool = false
    @Published public var searchProgress: SearchProgress = SearchProgress()
    @Published public var searchHistory: [String]

    @Published public var history: [WatchHistoryEntry]
    @Published public var favorites: [FavoriteEntry]
    @Published public var settings: PlayerSettings
    @Published public var isPingingAll: Bool = false

    @Published public var detailVod: VodItem?
    @Published public var isDetailLoading: Bool = false
    @Published public var detailError: String?

    @Published public var toastMessage: String?

    private var homePage: Int = 1
    private var toastTask: Task<Void, Never>?
    private var homeTask: Task<Void, Never>?
    private var searchTask: Task<Void, Never>?
    private var detailTask: Task<Void, Never>?

    // 150 条内存详情缓存：首页/搜索已携带完整 routes 时 0ms 秒开起播
    private var vodMemoryCache: [String: VodItem] = [:]
    private var vodCacheOrder: [String] = []

    public init(store: LocalStore = LocalStore(), repository: CmsRepository = CmsRepository()) {
        self.store = store
        self.repository = repository

        let loadedSources = store.loadSources()
        self.sources = loadedSources
        if let savedActive = store.loadActiveSourceId(), loadedSources.contains(where: { $0.id == savedActive }) {
            self.activeSourceId = savedActive
        } else {
            self.activeSourceId = loadedSources.first?.id ?? DemoMockSource.sourceId
        }

        self.searchHistory = store.loadSearchHistory()
        self.history = store.loadHistory()
        self.favorites = store.loadFavorites()
        let loadedSettings = store.loadSettings()
        self.settings = loadedSettings

        LocalHLSProxy.shared.setAdFilterEnabled(loadedSettings.adFilterEnabled)
        Task.detached(priority: .utility) {
            _ = LocalHLSProxy.shared.ensureStarted()
        }

        loadHome(typeId: "", page: 1, append: false)
    }

    private func cacheKey(sourceId: String, vodId: String) -> String {
        "\(sourceId)::\(vodId)"
    }

    public func primeDetail(_ vod: VodItem) {
        guard !vod.sourceId.isEmpty, !vod.vodId.isEmpty else { return }
        let key = cacheKey(sourceId: vod.sourceId, vodId: vod.vodId)
        vodMemoryCache[key] = vod
        vodCacheOrder.removeAll { $0 == key }
        vodCacheOrder.append(key)
        if vodCacheOrder.count > 150, let oldest = vodCacheOrder.first {
            vodCacheOrder.removeFirst()
            vodMemoryCache.removeValue(forKey: oldest)
        }
    }

    private func primeAll(_ items: [VodItem]) {
        for item in items where !item.routes.isEmpty {
            primeDetail(item)
        }
    }

    private func getCachedVod(sourceId: String, vodId: String) -> VodItem? {
        if let hit = vodMemoryCache[cacheKey(sourceId: sourceId, vodId: vodId)] {
            return hit
        }
        return homeItems.first { $0.sourceId == sourceId && $0.vodId == vodId }
            ?? searchResults.first { $0.sourceId == sourceId && $0.vodId == vodId }
    }

    public func showToast(_ message: String) {
        toastTask?.cancel()
        toastMessage = message
        toastTask = Task { [weak self] in
            try? await Task.sleep(nanoseconds: 2_200_000_000)
            guard !Task.isCancelled else { return }
            self?.toastMessage = nil
        }
    }

    public func getActiveSource() -> VideoSource {
        sources.first { $0.id == activeSourceId }
            ?? sources.first { $0.enabled }
            ?? DemoMockSource.defaultSource
    }

    public func selectActiveSource(_ sourceId: String) {
        guard activeSourceId != sourceId else { return }
        activeSourceId = sourceId
        store.saveActiveSourceId(sourceId)
        activeTypeId = ""
        categories = [CmsClass(typeId: "", typeName: "最新")]
        loadHome(typeId: "", page: 1, append: false)
        if let source = sources.first(where: { $0.id == sourceId }) {
            showToast("已切换主源：\(source.name)")
        }
    }

    public func selectCategory(_ typeId: String) {
        if activeTypeId == typeId && !homeItems.isEmpty { return }
        activeTypeId = typeId
        loadHome(typeId: typeId, page: 1, append: false)
    }

    public func retryHome() {
        loadHome(typeId: activeTypeId, page: 1, append: false)
    }

    public func loadMoreHome() {
        guard !isHomeLoading, !isLoadingMore, hasMore else { return }
        loadHome(typeId: activeTypeId, page: homePage + 1, append: true)
    }

    private func loadHome(typeId: String, page: Int, append: Bool) {
        let source = getActiveSource()
        if !append {
            homeTask?.cancel()
        }
        homeTask = Task { [weak self] in
            guard let self else { return }
            if append {
                self.isLoadingMore = true
            } else {
                self.isHomeLoading = true
                self.homeError = nil
            }

            let result = await self.repository.fetchVodList(source: source, typeId: typeId, page: page)
            guard !Task.isCancelled else { return }

            switch result {
            case .success(let (items, cats)):
                self.primeAll(items)
                if !cats.isEmpty { self.categories = cats }
                if append {
                    var seen = Set(self.homeItems.map { $0.id })
                    let uniqueNew = items.filter { seen.insert($0.id).inserted }
                    self.homeItems.append(contentsOf: uniqueNew)
                } else {
                    self.homeItems = items
                }
                self.homePage = page
                self.hasMore = !items.isEmpty
            case .failure(let err):
                if !append {
                    self.homeError = err.localizedDescription
                    self.homeItems = []
                } else {
                    self.hasMore = false
                }
            }

            self.isHomeLoading = false
            self.isLoadingMore = false
        }
    }

    public func search(_ keyword: String) {
        let q = keyword.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty else { return }
        let nextHistory = Array(([q] + searchHistory.filter { $0 != q }).prefix(12))
        searchHistory = nextHistory
        store.saveSearchHistory(nextHistory)

        searchTask?.cancel()
        let enabledCount = sources.filter { $0.enabled }.count
        searchTask = Task { [weak self] in
            guard let self else { return }
            self.isSearching = true
            self.searchResults = []
            self.searchProgress = SearchProgress(completed: 0, failed: 0, total: enabledCount)

            let finalResults = await self.repository.searchAllSources(
                sources: self.sources,
                keyword: q
            ) { [weak self] partial, completed, failed, total in
                await MainActor.run {
                    guard let self else { return }
                    self.primeAll(partial)
                    self.searchResults = partial
                    self.searchProgress = SearchProgress(completed: completed, failed: failed, total: total)
                }
            }
            guard !Task.isCancelled else { return }
            self.primeAll(finalResults)
            self.searchResults = finalResults
            self.isSearching = false
        }
    }

    public func clearSearchResults() {
        searchTask?.cancel()
        isSearching = false
        searchResults = []
        searchProgress = SearchProgress()
    }

    public func clearSearchHistory() {
        searchHistory = []
        store.saveSearchHistory([])
        showToast("已清空搜索历史")
    }

    public func loadDetail(sourceId: String, vodId: String, forceRefresh: Bool = false) {
        let source = sources.first { $0.id == sourceId } ?? DemoMockSource.defaultSource
        detailTask?.cancel()

        if !forceRefresh,
           let cached = getCachedVod(sourceId: sourceId, vodId: vodId),
           cached.routes.contains(where: { !$0.episodes.isEmpty }) {
            // 0ms 秒开起播
            detailVod = cached
            detailError = nil
            isDetailLoading = false

            let needsEnrich = cached.vodContent.isEmpty || cached.vodActor.isEmpty
            if needsEnrich && !source.isMock && source.id != DemoMockSource.sourceId {
                detailTask = Task { [weak self] in
                    guard let self else { return }
                    if case .success(let fresh) = await self.repository.fetchDetail(source: source, vodId: vodId),
                       !Task.isCancelled,
                       var current = self.detailVod,
                       current.sourceId == sourceId && current.vodId == vodId {
                        if !fresh.vodContent.isEmpty { current.vodContent = fresh.vodContent }
                        if !fresh.vodActor.isEmpty { current.vodActor = fresh.vodActor }
                        if !fresh.vodDirector.isEmpty { current.vodDirector = fresh.vodDirector }
                        if !fresh.vodScore.isEmpty { current.vodScore = fresh.vodScore }
                        if !fresh.vodYear.isEmpty { current.vodYear = fresh.vodYear }
                        if !fresh.vodArea.isEmpty { current.vodArea = fresh.vodArea }
                        if !fresh.vodRemarks.isEmpty { current.vodRemarks = fresh.vodRemarks }
                        self.primeDetail(current)
                        self.detailVod = current
                    }
                }
            }
            return
        }

        detailVod = nil
        detailError = nil
        isDetailLoading = true

        detailTask = Task { [weak self] in
            guard let self else { return }
            let result = await self.repository.fetchDetail(source: source, vodId: vodId)
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let item):
                self.primeDetail(item)
                self.detailVod = item
                self.detailError = nil
            case .failure(let err):
                self.detailVod = nil
                self.detailError = err.localizedDescription
            }
            self.isDetailLoading = false
        }
    }

    public func getSavedProgress(sourceId: String, vodId: String) -> WatchHistoryEntry? {
        history.first { $0.sourceId == sourceId && $0.vodId == vodId }
    }

    public func saveWatchProgress(_ entry: WatchHistoryEntry) {
        let next = Array(([entry] + history.filter { !($0.sourceId == entry.sourceId && $0.vodId == entry.vodId) }).prefix(30))
        history = next
        store.saveHistory(next)
    }

    public func clearHistory() {
        history = []
        store.saveHistory([])
        showToast("已清空观看记录")
    }

    public func toggleFavorite(_ vod: VodItem) {
        let exists = favorites.contains { $0.sourceId == vod.sourceId && $0.vodId == vod.vodId }
        if exists {
            favorites = favorites.filter { !($0.sourceId == vod.sourceId && $0.vodId == vod.vodId) }
            showToast("已取消收藏")
        } else {
            let entry = FavoriteEntry(
                sourceId: vod.sourceId,
                sourceName: vod.sourceName,
                vodId: vod.vodId,
                vodName: vod.vodName,
                vodPic: vod.vodPic,
                vodRemarks: vod.vodRemarks,
                vodYear: vod.vodYear,
                vodScore: vod.vodScore
            )
            favorites = [entry] + favorites
            showToast("已加入收藏")
        }
        store.saveFavorites(favorites)
    }

    public func removeFavorite(sourceId: String, vodId: String) {
        favorites = favorites.filter { !($0.sourceId == sourceId && $0.vodId == vodId) }
        store.saveFavorites(favorites)
        showToast("已移除收藏")
    }

    public func updateSettings(_ transform: (inout PlayerSettings) -> Void) {
        var next = settings
        transform(&next)
        settings = next
        LocalHLSProxy.shared.setAdFilterEnabled(next.adFilterEnabled)
        store.saveSettings(next)
    }

    public func addSource(name: String, apiUrl: String) -> Result<Void, Error> {
        let cleanName = name.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanUrl = apiUrl.trimmingCharacters(in: .whitespacesAndNewlines).trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        guard !cleanName.isEmpty else {
            return .failure(NSError(domain: "LibrePlay", code: 1, userInfo: [NSLocalizedDescriptionKey: "站点名称不能为空"]))
        }
        let lower = cleanUrl.lowercased()
        guard lower.hasPrefix("http://") || lower.hasPrefix("https://") else {
            return .failure(NSError(domain: "LibrePlay", code: 2, userInfo: [NSLocalizedDescriptionKey: "API URL 必须以 http:// 或 https:// 开头"]))
        }
        guard !sources.contains(where: { $0.apiUrl.caseInsensitiveCompare(cleanUrl) == .orderedSame }) else {
            return .failure(NSError(domain: "LibrePlay", code: 3, userInfo: [NSLocalizedDescriptionKey: "该视频源地址已存在"]))
        }

        let shortId = String(UUID().uuidString.prefix(8)).lowercased()
        let added = VideoSource(id: "custom_\(shortId)", name: cleanName, apiUrl: cleanUrl)
        sources.append(added)
        store.saveSources(sources)
        showToast("已添加源：\(cleanName)")
        return .success(())
    }

    public func importSourcesFromJson(_ rawJson: String) -> Result<Int, Error> {
        switch CmsParser.parseBatchSourcesJson(rawJson) {
        case .failure(let err):
            return .failure(err)
        case .success(let imported):
            let existingUrls = Set(sources.map { $0.apiUrl.lowercased() })
            let uniqueNew = imported.filter { !existingUrls.contains($0.apiUrl.lowercased()) }
            guard !uniqueNew.isEmpty else {
                return .failure(NSError(domain: "LibrePlay", code: 4, userInfo: [NSLocalizedDescriptionKey: "导入的站点均已存在"]))
            }
            sources.append(contentsOf: uniqueNew)
            store.saveSources(sources)
            showToast("成功导入 \(uniqueNew.count) 个视频源")
            return .success(uniqueNew.count)
        }
    }

    public func toggleSourceEnabled(sourceId: String, enabled: Bool) {
        guard let idx = sources.firstIndex(where: { $0.id == sourceId }) else { return }
        sources[idx].enabled = enabled
        store.saveSources(sources)
    }

    public func deleteSource(_ sourceId: String) {
        if sources.count <= 1 {
            showToast("请至少保留一个可用视频源")
            return
        }
        let removed = sources.first { $0.id == sourceId }
        sources.removeAll { $0.id == sourceId }
        store.saveSources(sources)
        if activeSourceId == sourceId {
            let nextId = sources.first?.id ?? DemoMockSource.sourceId
            activeSourceId = nextId
            store.saveActiveSourceId(nextId)
            loadHome(typeId: "", page: 1, append: false)
        }
        if let removed {
            showToast("已删除：\(removed.name)")
        }
    }

    public func pingSource(_ sourceId: String) {
        guard let idx = sources.firstIndex(where: { $0.id == sourceId }) else { return }
        sources[idx].status = "testing"
        let target = sources[idx]

        Task { [weak self] in
            guard let self else { return }
            let ms = await self.repository.pingSource(target)
            guard let currentIdx = self.sources.firstIndex(where: { $0.id == sourceId }) else { return }
            if let ms {
                self.sources[currentIdx].latencyMs = ms
                self.sources[currentIdx].status = ms < 800 ? "online" : "slow"
            } else {
                self.sources[currentIdx].latencyMs = nil
                self.sources[currentIdx].status = "timeout"
            }
            self.store.saveSources(self.sources)
        }
    }

    public func pingAllSources() {
        guard !isPingingAll else { return }
        isPingingAll = true
        let targets = sources
        for i in sources.indices {
            sources[i].status = "testing"
        }

        Task { [weak self] in
            guard let self else { return }
            await withTaskGroup(of: (String, Int64?).self) { group in
                for src in targets {
                    group.addTask {
                        let ms = await self.repository.pingSource(src)
                        return (src.id, ms)
                    }
                }
                for await (id, ms) in group {
                    if let idx = self.sources.firstIndex(where: { $0.id == id }) {
                        if let ms {
                            self.sources[idx].latencyMs = ms
                            self.sources[idx].status = ms < 800 ? "online" : "slow"
                        } else {
                            self.sources[idx].latencyMs = nil
                            self.sources[idx].status = "timeout"
                        }
                    }
                }
            }
            self.store.saveSources(self.sources)
            self.isPingingAll = false
            let onlineCount = self.sources.filter { $0.status == "online" || $0.status == "slow" }.count
            self.showToast("全部测速完成：\(onlineCount)/\(self.sources.count) 可用")
        }
    }
}
