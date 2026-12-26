package com.libreplay.app.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.libreplay.app.data.local.LocalStore
import com.libreplay.app.data.mock.DemoMockSource
import com.libreplay.app.data.model.CmsClass
import com.libreplay.app.data.model.FavoriteEntry
import com.libreplay.app.data.model.OfflineDownloadItem
import com.libreplay.app.data.model.OfflineDownloadMeta
import com.libreplay.app.data.model.PlayEpisode
import com.libreplay.app.data.model.PlayRoute
import com.libreplay.app.data.model.PlayerSettings
import com.libreplay.app.data.model.SearchProgress
import com.libreplay.app.data.model.VideoSource
import com.libreplay.app.data.model.VodItem
import com.libreplay.app.data.model.WatchHistoryEntry
import com.libreplay.app.data.network.CmsRepository
import com.libreplay.app.data.network.PlayerHttpClient
import com.libreplay.app.data.offline.OfflineCacheManager
import com.libreplay.app.data.parser.CmsParser
import com.libreplay.app.util.PlayerControlHelper
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val store = LocalStore(application)
    private val repository = CmsRepository()

    private val _sources = MutableStateFlow(store.loadSources())
    val sources: StateFlow<List<VideoSource>> = _sources.asStateFlow()

    private val _activeSourceId = MutableStateFlow(
        store.loadActiveSourceId()?.takeIf { savedId ->
            _sources.value.any { it.id == savedId && it.enabled }
        }
            ?: _sources.value.firstOrNull { it.enabled }?.id
            ?: _sources.value.firstOrNull()?.id
            ?: DemoMockSource.SOURCE_ID
    )
    val activeSourceId: StateFlow<String> = _activeSourceId.asStateFlow()

    private val _categories = MutableStateFlow<List<CmsClass>>(emptyList())
    val categories: StateFlow<List<CmsClass>> = _categories.asStateFlow()

    private val _activeTypeId = MutableStateFlow("")
    val activeTypeId: StateFlow<String> = _activeTypeId.asStateFlow()

    private val _homeItems = MutableStateFlow<List<VodItem>>(emptyList())
    val homeItems: StateFlow<List<VodItem>> = _homeItems.asStateFlow()

    private val _isHomeLoading = MutableStateFlow(false)
    val isHomeLoading: StateFlow<Boolean> = _isHomeLoading.asStateFlow()

    private val _isLoadingMore = MutableStateFlow(false)
    val isLoadingMore: StateFlow<Boolean> = _isLoadingMore.asStateFlow()

    private val _homePage = MutableStateFlow(1)
    private val _hasMore = MutableStateFlow(true)
    val hasMore: StateFlow<Boolean> = _hasMore.asStateFlow()

    private val _homeError = MutableStateFlow<String?>(null)
    val homeError: StateFlow<String?> = _homeError.asStateFlow()

    private val _searchResults = MutableStateFlow<List<VodItem>>(emptyList())
    val searchResults: StateFlow<List<VodItem>> = _searchResults.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val _searchProgress = MutableStateFlow(SearchProgress())
    val searchProgress: StateFlow<SearchProgress> = _searchProgress.asStateFlow()

    private val _searchHistory = MutableStateFlow(store.loadSearchHistory())
    val searchHistory: StateFlow<List<String>> = _searchHistory.asStateFlow()

    private val _history = MutableStateFlow(store.loadHistory())
    val history: StateFlow<List<WatchHistoryEntry>> = _history.asStateFlow()

    private val _favorites = MutableStateFlow(store.loadFavorites())
    val favorites: StateFlow<List<FavoriteEntry>> = _favorites.asStateFlow()

    private val _settings = MutableStateFlow(
        store.loadSettings().let { loaded ->
            loaded.copy(
                skipIntroSec = PlayerControlHelper.clampSkipSeconds(loaded.skipIntroSec),
                skipOutroSec = PlayerControlHelper.clampSkipSeconds(loaded.skipOutroSec)
            )
        }
    )
    val settings: StateFlow<PlayerSettings> = _settings.asStateFlow()

    private val _isPingingAll = MutableStateFlow(false)
    val isPingingAll: StateFlow<Boolean> = _isPingingAll.asStateFlow()

    private val _detailVod = MutableStateFlow<VodItem?>(null)
    val detailVod: StateFlow<VodItem?> = _detailVod.asStateFlow()

    private val _isDetailLoading = MutableStateFlow(false)
    val isDetailLoading: StateFlow<Boolean> = _isDetailLoading.asStateFlow()

    private val _detailError = MutableStateFlow<String?>(null)
    val detailError: StateFlow<String?> = _detailError.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    // 离线缓存响应式状态流（由全局单例 OfflineCacheManager 驱动）
    val offlineDownloads: StateFlow<List<OfflineDownloadItem>> = OfflineCacheManager.downloads
    val offlineDownloadsById: StateFlow<Map<String, OfflineDownloadItem>> = OfflineCacheManager.downloadsById
    val hasActiveDownloads: StateFlow<Boolean> = OfflineCacheManager.hasActiveDownloads

    private var toastJob: Job? = null
    private var homeJob: Job? = null
    private var categoryProbeJob: Job? = null
    private var searchJob: Job? = null
    private var detailJob: Job? = null
    private var latestHomeVodIds: List<String> = emptyList()

    // 从离线缓存抽屉点击进入播放页时的一次性目标集定位（保证精确起播所点剧集，不依赖在线接口）
    @Volatile
    private var pendingPlaybackTarget: Triple<String, String, String>? = null

    // 内存影片详情缓存：首页/搜索 ac=videolist 已携带完整播放线路时，点击详情 0ms 秒开起播
    private val vodMemoryCache = LinkedHashMap<String, VodItem>(64, 0.75f, true)

    private fun cacheKey(sourceId: String, vodId: String): String = "$sourceId::$vodId"

    @Synchronized
    fun primeDetail(vod: VodItem) {
        if (vod.sourceId.isBlank() || vod.vodId.isBlank()) return
        vodMemoryCache[cacheKey(vod.sourceId, vod.vodId)] = vod
        if (vodMemoryCache.size > 150) {
            val oldestKey = vodMemoryCache.entries.firstOrNull()?.key
            if (oldestKey != null) vodMemoryCache.remove(oldestKey)
        }
    }

    @Synchronized
    private fun primeAll(items: List<VodItem>) {
        for (item in items) {
            if (item.routes.isNotEmpty()) {
                primeDetail(item)
            }
        }
    }

    @Synchronized
    private fun getCachedVod(sourceId: String, vodId: String): VodItem? {
        return vodMemoryCache[cacheKey(sourceId, vodId)]
            ?: _homeItems.value.find { it.sourceId == sourceId && it.vodId == vodId }
            ?: _searchResults.value.find { it.sourceId == sourceId && it.vodId == vodId }
    }

    init {
        PlayerHttpClient.setAdFilterEnabled(_settings.value.adFilterEnabled)
        OfflineCacheManager.ensureInitialized(application)
        loadHome(typeId = "", page = 1, append = false, allowFallback = true)
    }

    fun enqueueEpisodeDownload(
        vod: VodItem,
        routeName: String,
        episode: PlayEpisode,
        episodeIndex: Int
    ) {
        if (!episode.isDirectStream || episode.url.isBlank()) {
            showToast("当前线路非直链流，请切换直链后再缓存")
            return
        }
        val meta = OfflineDownloadMeta(
            vodId = vod.vodId,
            vodName = vod.vodName,
            vodPic = vod.vodPic,
            episodeTitle = episode.title,
            streamUrl = episode.url.trim(),
            sourceId = vod.sourceId,
            sourceName = vod.sourceName,
            episodeIndex = episodeIndex,
            routeName = routeName
        )
        OfflineCacheManager.enqueueDownload(getApplication(), meta)
        showToast("已加入离线缓存：${episode.title}")
    }

    fun retryOfflineDownload(item: OfflineDownloadItem) {
        OfflineCacheManager.enqueueDownload(getApplication(), item.meta)
        showToast("正在重试缓存：${item.meta.episodeTitle}")
    }

    fun removeOfflineDownload(contentId: String, label: String? = null) {
        OfflineCacheManager.removeDownload(getApplication(), contentId)
        showToast(if (!label.isNullOrBlank()) "已移除缓存：$label" else "已删除离线缓存")
    }

    fun clearAllOfflineDownloads() {
        if (offlineDownloads.value.isEmpty()) return
        OfflineCacheManager.removeAllDownloads(getApplication())
        showToast("已清空全部离线缓存")
    }

    /**
     * 从离线缓存抽屉点击已缓存项时调用：
     * 无论是否断网/飞行模式，均立即构造可离线秒播的 VodItem 并定位到目标剧集直链。
     */
    fun prepareOfflinePlayback(item: OfflineDownloadItem): VodItem {
        val targetSourceId = item.meta.sourceId.ifBlank { OFFLINE_SOURCE_ID }
        val targetUrl = item.meta.streamUrl.trim()

        // 若内存中已有同影片且包含该直链，直接复用完整在线选集上下文
        val inMemory = getCachedVod(targetSourceId, item.meta.vodId)
        if (inMemory != null && inMemory.routes.any { r ->
                r.episodes.any { it.url.trim() == targetUrl }
            }
        ) {
            pendingPlaybackTarget = Triple(inMemory.sourceId, inMemory.vodId, targetUrl)
            return inMemory
        }

        // 否则纯离线构造：聚合该影片所有本地已缓存剧集，断网状态下 0 网络请求直接秒播
        val offlineVod = buildOfflineVodItem(item)
        primeDetail(offlineVod)
        _detailVod.value = offlineVod
        _detailError.value = null
        _isDetailLoading.value = false
        pendingPlaybackTarget = Triple(offlineVod.sourceId, offlineVod.vodId, targetUrl)
        return offlineVod
    }

    fun consumePendingPlaybackStreamUrl(sourceId: String, vodId: String): String? {
        val target = pendingPlaybackTarget ?: return null
        if (target.first == sourceId && target.second == vodId) {
            pendingPlaybackTarget = null
            return target.third
        }
        return null
    }

    private fun buildOfflineVodItem(primary: OfflineDownloadItem): VodItem {
        val primarySource = primary.meta.sourceId.trim()
        val sameVodItems = offlineDownloads.value
            .filter { dl ->
                val sameVod = dl.meta.vodId == primary.meta.vodId
                val dlSource = dl.meta.sourceId.trim()
                val sameSource = primarySource.isEmpty() || dlSource.isEmpty() || dlSource == primarySource
                sameVod && sameSource && (dl.isCompleted || dl.contentId == primary.contentId)
            }
            .sortedBy { it.meta.episodeIndex }
            .ifEmpty { listOf(primary) }

        val episodes = sameVodItems.map { dl ->
            PlayEpisode(
                title = dl.meta.episodeTitle.ifBlank { "第${dl.meta.episodeIndex + 1}集" },
                url = dl.meta.streamUrl.trim(),
                isDirectStream = true
            )
        }
        val routeName = primary.meta.routeName.ifBlank { "离线缓存" }
        val sourceId = primary.meta.sourceId.ifBlank { OFFLINE_SOURCE_ID }
        val sourceName = primary.meta.sourceName.ifBlank { "本地离线" }

        return VodItem(
            sourceId = sourceId,
            sourceName = sourceName,
            vodId = primary.meta.vodId,
            vodName = primary.meta.vodName.ifBlank { "离线视频" },
            vodPic = primary.meta.vodPic,
            vodRemarks = "已离线缓存",
            typeName = "离线缓存",
            vodYear = "",
            vodArea = "",
            vodContent = "当前影片正在从本地离线缓存播放，无需网络连接。",
            routes = listOf(
                PlayRoute(
                    name = routeName,
                    episodes = episodes,
                    isDirectStream = true
                )
            )
        )
    }

    fun showToast(message: String) {
        toastJob?.cancel()
        _toastMessage.value = message
        toastJob = viewModelScope.launch {
            delay(2200L)
            _toastMessage.value = null
        }
    }

    fun getActiveSource(): VideoSource {
        return _sources.value.find { it.id == _activeSourceId.value }
            ?: _sources.value.firstOrNull()
            ?: DemoMockSource.defaultSource
    }

    fun selectSource(sourceId: String) {
        val target = _sources.value.find { it.id == sourceId } ?: return
        if (_activeSourceId.value == sourceId && _homeItems.value.isNotEmpty() && _homeError.value == null) return
        categoryProbeJob?.cancel()
        _activeSourceId.value = sourceId
        store.saveActiveSourceId(sourceId)
        _activeTypeId.value = ""
        _categories.value = emptyList()
        _homeItems.value = emptyList()
        latestHomeVodIds = emptyList()
        // 用户主动切换数据源时严格加载所选源，不静默回退到其他源
        loadHome(typeId = "", page = 1, append = false, allowFallback = false)
        showToast("已切换主源：${target.name}")
    }

    fun selectCategory(typeId: String) {
        if (_activeTypeId.value == typeId && _homeItems.value.isNotEmpty()) return
        _activeTypeId.value = typeId
        loadHome(typeId = typeId, page = 1, append = false, allowFallback = false)
    }

    fun retryHome() {
        loadHome(
            typeId = _activeTypeId.value,
            page = 1,
            append = false,
            allowFallback = _activeTypeId.value.isEmpty()
        )
    }

    fun loadMoreHome() {
        if (_isHomeLoading.value || _isLoadingMore.value || !_hasMore.value) return
        loadHome(typeId = _activeTypeId.value, page = _homePage.value + 1, append = true, allowFallback = false)
    }

    private fun loadHome(
        typeId: String,
        page: Int,
        append: Boolean,
        allowFallback: Boolean = false
    ) {
        val primarySource = getActiveSource()
        if (!append) {
            homeJob?.cancel()
            if (typeId.isEmpty()) {
                categoryProbeJob?.cancel()
            }
        }
        homeJob = viewModelScope.launch {
            if (append) {
                _isLoadingMore.value = true
            } else {
                _isHomeLoading.value = true
                _homeError.value = null
            }

            // 仅在冷启动/显式允许回退且为全部分类首屏时，才顺延尝试备用启用源；用户主动切源严格使用所选源
            val candidates = if (allowFallback && !append && page == 1 && typeId.isEmpty()) {
                val backups = _sources.value
                    .filter { it.enabled && it.id != primarySource.id }
                    .take(3)
                listOf(primarySource) + backups
            } else {
                listOf(primarySource)
            }

            var loadedSuccess = false
            var lastErrorMsg: String? = null

            for (candidate in candidates) {
                val result = repository.fetchVodList(candidate, typeId, page)
                val pair = result.getOrNull()
                if (pair != null && (append || pair.first.isNotEmpty() || candidate == candidates.last())) {
                    val (items, cats) = pair
                    if (candidate.id != _activeSourceId.value) {
                        _activeSourceId.value = candidate.id
                        store.saveActiveSourceId(candidate.id)
                    }
                    primeAll(items)

                    // 若用户主动点击某分类，检查返回结果是否真正生效；若服务端忽略 t= 参数，则自动隐藏分类栏
                    if (!append && page == 1 && typeId.isNotEmpty()) {
                        val targetName = _categories.value.find { it.typeId == typeId }?.typeName.orEmpty()
                        val effective = CmsRepository.isCategoryFilterEffective(
                            latestVodIds = latestHomeVodIds,
                            categoryItems = items,
                            targetTypeName = targetName
                        )
                        if (!effective && latestHomeVodIds.isNotEmpty()) {
                            repository.markCategorySupport(candidate, false)
                            _categories.value = emptyList()
                            _activeTypeId.value = ""
                            showToast("当前片源暂不支持分类筛选，已自动隐藏分类栏")
                            loadHome(typeId = "", page = 1, append = false, allowFallback = false)
                            return@launch
                        }
                    }

                    if (!append && page == 1 && typeId.isEmpty()) {
                        latestHomeVodIds = items.map { it.vodId }
                        if (cats.size > 1) {
                            // 后台轻量探测该数据源分类是否真正生效，生效才展示分类栏，失效则保持隐藏
                            _categories.value = emptyList()
                            categoryProbeJob?.cancel()
                            categoryProbeJob = viewModelScope.launch {
                                val supported = repository.verifyCategoryFilterSupport(
                                    source = candidate,
                                    categories = cats,
                                    latestItems = items
                                )
                                if (_activeSourceId.value == candidate.id) {
                                    _categories.value = if (supported) cats else emptyList()
                                    if (!supported && _activeTypeId.value.isNotEmpty()) {
                                        _activeTypeId.value = ""
                                    }
                                }
                            }
                        } else {
                            _categories.value = emptyList()
                        }
                    }

                    _homeItems.value = if (append) {
                        (_homeItems.value + items).distinctBy { "${it.sourceId}_${it.vodId}" }
                    } else {
                        items
                    }
                    _homePage.value = page
                    _hasMore.value = items.isNotEmpty()
                    loadedSuccess = true
                    break
                } else {
                    lastErrorMsg = result.exceptionOrNull()?.message ?: "加载失败"
                }
            }

            if (!loadedSuccess) {
                if (!append) {
                    _homeError.value = lastErrorMsg ?: "内容加载失败，请检查网络后重试"
                    _homeItems.value = emptyList()
                } else {
                    _hasMore.value = false
                }
            }

            _isHomeLoading.value = false
            _isLoadingMore.value = false
        }
    }

    fun search(keyword: String) {
        val q = keyword.trim()
        if (q.isEmpty()) return
        val nextHistory = (listOf(q) + _searchHistory.value.filterNot { it == q }).take(12)
        _searchHistory.value = nextHistory
        store.saveSearchHistory(nextHistory)

        searchJob?.cancel()
        val enabledCount = _sources.value.count { it.enabled }
        searchJob = viewModelScope.launch {
            _isSearching.value = true
            _searchResults.value = emptyList()
            _searchProgress.value = SearchProgress(completed = 0, failed = 0, total = enabledCount)

            val finalResults = repository.searchAllSources(
                sources = _sources.value,
                keyword = q,
                onBatch = { partial, completed, failed, total ->
                    primeAll(partial)
                    _searchResults.value = partial
                    _searchProgress.value = SearchProgress(completed, failed, total)
                }
            )
            primeAll(finalResults)
            _searchResults.value = finalResults
            _isSearching.value = false
        }
    }

    fun clearSearchResults() {
        searchJob?.cancel()
        _isSearching.value = false
        _searchResults.value = emptyList()
        _searchProgress.value = SearchProgress()
    }

    fun clearSearchHistory() {
        _searchHistory.value = emptyList()
        store.saveSearchHistory(emptyList())
        showToast("已清空搜索历史")
    }

    fun loadDetail(sourceId: String, vodId: String, forceRefresh: Boolean = false) {
        val matchedSource = _sources.value.find { it.id == sourceId }
        val source = matchedSource ?: DemoMockSource.defaultSource
        detailJob?.cancel()

        val cached = if (!forceRefresh) getCachedVod(sourceId, vodId) else null

        if (cached != null && cached.routes.any { it.episodes.isNotEmpty() }) {
            // 首页/搜索/离线缓存已携带完整播放线路：0ms 立即透传给播放器起播（断网可用）
            _detailVod.value = cached
            _detailError.value = null
            _isDetailLoading.value = false

            // 若简介或演职员信息缺失且为真实在线源（排除离线构造影片），后台静默尝试补全元信息
            val isOfflineConstructed = cached.vodRemarks == "已离线缓存"
            val needsMetadataEnrich = !isOfflineConstructed &&
                (cached.vodContent.isBlank() || cached.vodActor.isBlank())
            if (needsMetadataEnrich &&
                sourceId != OFFLINE_SOURCE_ID &&
                matchedSource != null &&
                !source.isMock &&
                source.id != DemoMockSource.SOURCE_ID
            ) {
                detailJob = viewModelScope.launch {
                    repository.fetchDetail(source, vodId).onSuccess { fresh ->
                        val current = _detailVod.value
                        if (current != null && current.sourceId == sourceId && current.vodId == vodId) {
                            val merged = current.copy(
                                vodContent = fresh.vodContent.ifBlank { current.vodContent },
                                vodActor = fresh.vodActor.ifBlank { current.vodActor },
                                vodDirector = fresh.vodDirector.ifBlank { current.vodDirector },
                                vodScore = fresh.vodScore.ifBlank { current.vodScore },
                                vodYear = fresh.vodYear.ifBlank { current.vodYear },
                                vodArea = fresh.vodArea.ifBlank { current.vodArea },
                                vodRemarks = fresh.vodRemarks.ifBlank { current.vodRemarks }
                            )
                            primeDetail(merged)
                            _detailVod.value = merged
                        }
                    }
                }
            }
            return
        }

        // 若处于断网或冷进入状态且本地存在该影片已完成离线缓存，优先无感兜底秒播
        val offlineMatch = findCompletedOfflineItem(sourceId, vodId)
        if (!forceRefresh && sourceId == OFFLINE_SOURCE_ID && offlineMatch != null) {
            val offlineVod = buildOfflineVodItem(offlineMatch)
            primeDetail(offlineVod)
            _detailVod.value = offlineVod
            _detailError.value = null
            _isDetailLoading.value = false
            return
        }

        // 从收藏/观看历史冷进入或缺少播放线路时：立刻清空旧数据并拉取 ac=detail
        _detailVod.value = null
        _detailError.value = null
        _isDetailLoading.value = true

        detailJob = viewModelScope.launch {
            repository.fetchDetail(source, vodId)
                .onSuccess { item ->
                    primeDetail(item)
                    _detailVod.value = item
                    _detailError.value = null
                }
                .onFailure { err ->
                    // 断网兜底：若该影片存在本地离线缓存剧集，不报网络异常直接离线进入播放
                    val fallbackOffline = findCompletedOfflineItem(sourceId, vodId)
                    if (fallbackOffline != null) {
                        val offlineVod = buildOfflineVodItem(fallbackOffline)
                        primeDetail(offlineVod)
                        _detailVod.value = offlineVod
                        _detailError.value = null
                    } else {
                        _detailVod.value = null
                        _detailError.value = err.message ?: "获取影片详情失败"
                    }
                }
            _isDetailLoading.value = false
        }
    }

    private fun findCompletedOfflineItem(sourceId: String, vodId: String): OfflineDownloadItem? {
        val completed = offlineDownloads.value.filter { it.meta.vodId == vodId && it.isCompleted }
        if (completed.isEmpty()) return null
        return completed.firstOrNull { it.meta.sourceId == sourceId }
            ?: completed.firstOrNull { it.meta.sourceId.isBlank() }
            ?: if (sourceId == OFFLINE_SOURCE_ID) completed.firstOrNull() else null
    }

    fun getSavedProgress(sourceId: String, vodId: String): WatchHistoryEntry? {
        return _history.value.find { it.sourceId == sourceId && it.vodId == vodId }
    }

    fun saveWatchProgress(entry: WatchHistoryEntry) {
        val next = listOf(entry) + _history.value.filterNot {
            it.sourceId == entry.sourceId && it.vodId == entry.vodId
        }
        _history.value = next.take(30)
        store.saveHistory(_history.value)
    }

    fun clearHistory() {
        _history.value = emptyList()
        store.saveHistory(emptyList())
        showToast("已清空观看记录")
    }

    fun toggleFavorite(vod: VodItem) {
        val exists = _favorites.value.any { it.sourceId == vod.sourceId && it.vodId == vod.vodId }
        val next = if (exists) {
            showToast("已取消收藏")
            _favorites.value.filterNot { it.sourceId == vod.sourceId && it.vodId == vod.vodId }
        } else {
            showToast("已加入收藏")
            listOf(
                FavoriteEntry(
                    sourceId = vod.sourceId,
                    sourceName = vod.sourceName,
                    vodId = vod.vodId,
                    vodName = vod.vodName,
                    vodPic = vod.vodPic,
                    vodRemarks = vod.vodRemarks,
                    vodYear = vod.vodYear,
                    vodScore = vod.vodScore
                )
            ) + _favorites.value
        }
        _favorites.value = next
        store.saveFavorites(next)
    }

    fun removeFavorite(sourceId: String, vodId: String) {
        val next = _favorites.value.filterNot { it.sourceId == sourceId && it.vodId == vodId }
        _favorites.value = next
        store.saveFavorites(next)
        showToast("已移除收藏")
    }

    fun updateSettings(transform: (PlayerSettings) -> PlayerSettings) {
        val raw = transform(_settings.value)
        val next = raw.copy(
            skipIntroSec = PlayerControlHelper.clampSkipSeconds(raw.skipIntroSec),
            skipOutroSec = PlayerControlHelper.clampSkipSeconds(raw.skipOutroSec)
        )
        _settings.value = next
        PlayerHttpClient.setAdFilterEnabled(next.adFilterEnabled)
        store.saveSettings(next)
    }

    fun addSource(name: String, apiUrl: String): Result<Unit> {
        val cleanName = name.trim()
        val cleanUrl = apiUrl.trim().trimEnd('/')
        if (cleanName.isBlank()) return Result.failure(IllegalArgumentException("请输入站点名称"))
        if (!cleanUrl.startsWith("http://", ignoreCase = true) &&
            !cleanUrl.startsWith("https://", ignoreCase = true)
        ) {
            return Result.failure(IllegalArgumentException("请输入有效的 http:// 或 https:// 接口地址"))
        }
        if (_sources.value.any { it.apiUrl.equals(cleanUrl, ignoreCase = true) }) {
            return Result.failure(IllegalArgumentException("该数据源地址已存在"))
        }

        val newSrc = VideoSource(
            id = "custom_${UUID.randomUUID().toString().take(8)}",
            name = cleanName,
            apiUrl = cleanUrl,
            enabled = true,
            isMock = false
        )
        val next = _sources.value + newSrc
        _sources.value = next
        store.saveSources(next)
        showToast("已新增数据源：$cleanName")
        return Result.success(Unit)
    }

    fun importSourcesJson(rawJson: String): Result<Int> {
        return CmsParser.parseBatchSourcesJson(rawJson).map { imported ->
            val existingUrls = _sources.value.map { it.apiUrl.lowercase() }.toSet()
            val unique = imported.filterNot { it.apiUrl.lowercase() in existingUrls }
            val next = _sources.value + unique
            _sources.value = next
            store.saveSources(next)
            showToast(if (unique.isNotEmpty()) "成功导入 ${unique.size} 个数据源" else "所选数据源均已存在")
            unique.size
        }
    }

    fun toggleSourceEnabled(sourceId: String, enabled: Boolean) {
        val next = _sources.value.map {
            if (it.id == sourceId) it.copy(enabled = enabled) else it
        }
        _sources.value = next
        store.saveSources(next)
        showToast(if (enabled) "已启用该数据源" else "已停用该数据源")
    }

    fun deleteSource(sourceId: String) {
        if (_sources.value.size <= 1) {
            showToast("至少需要保留一个数据源")
            return
        }
        val next = _sources.value.filterNot { it.id == sourceId }
        _sources.value = next
        store.saveSources(next)
        if (_activeSourceId.value == sourceId) {
            categoryProbeJob?.cancel()
            val fallbackId = next.firstOrNull { it.enabled }?.id ?: next.first().id
            _activeSourceId.value = fallbackId
            store.saveActiveSourceId(fallbackId)
            _activeTypeId.value = ""
            _categories.value = emptyList()
            _homeItems.value = emptyList()
            latestHomeVodIds = emptyList()
            loadHome("", 1, false, allowFallback = true)
        }
        showToast("已删除数据源")
    }

    fun resetDefaultSources() {
        categoryProbeJob?.cancel()
        repository.clearCategoryCaches()
        val defaults = DemoMockSource.defaultSources
        _sources.value = defaults
        store.saveSources(defaults)
        val firstId = defaults.first().id
        _activeSourceId.value = firstId
        store.saveActiveSourceId(firstId)
        _activeTypeId.value = ""
        _categories.value = emptyList()
        _homeItems.value = emptyList()
        latestHomeVodIds = emptyList()
        loadHome("", 1, false, allowFallback = true)
        showToast("已恢复 ${defaults.size} 个默认内置资源")
    }

    private fun latencyStatus(ms: Long?): String = when {
        ms == null -> "timeout"
        ms > 1200L -> "slow"
        else -> "online"
    }

    fun pingSource(sourceId: String) {
        val target = _sources.value.find { it.id == sourceId } ?: return
        viewModelScope.launch {
            _sources.value = _sources.value.map {
                if (it.id == sourceId) it.copy(status = "testing") else it
            }
            val ms = repository.pingSource(target)
            val status = latencyStatus(ms)
            _sources.value = _sources.value.map {
                if (it.id == sourceId) it.copy(latencyMs = ms, status = status) else it
            }
            store.saveSources(_sources.value)
            showToast(if (ms != null) "${target.name} 响应 ${ms}ms" else "${target.name} 连接超时")
        }
    }

    fun pingAllSources() {
        if (_isPingingAll.value) return
        val currentList = _sources.value
        viewModelScope.launch {
            _isPingingAll.value = true
            _sources.value = currentList.map { it.copy(status = "testing") }
            currentList.map { src ->
                async {
                    val ms = repository.pingSource(src)
                    val status = latencyStatus(ms)
                    _sources.value = _sources.value.map {
                        if (it.id == src.id) it.copy(latencyMs = ms, status = status) else it
                    }
                }
            }.awaitAll()
            store.saveSources(_sources.value)
            _isPingingAll.value = false
            showToast("全部数据源测速完成")
        }
    }

    companion object {
        const val OFFLINE_SOURCE_ID = "offline-local"
    }
}
