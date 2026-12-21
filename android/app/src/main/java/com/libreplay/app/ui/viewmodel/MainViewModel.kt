package com.libreplay.app.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.libreplay.app.data.local.LocalStore
import com.libreplay.app.data.mock.DemoMockSource
import com.libreplay.app.data.model.CmsClass
import com.libreplay.app.data.model.FavoriteEntry
import com.libreplay.app.data.model.VideoSource
import com.libreplay.app.data.model.VodItem
import com.libreplay.app.data.model.WatchHistoryEntry
import com.libreplay.app.data.network.CmsRepository
import com.libreplay.app.data.parser.CmsParser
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

    private val _activeSourceId = MutableStateFlow(_sources.value.firstOrNull()?.id ?: DemoMockSource.SOURCE_ID)
    val activeSourceId: StateFlow<String> = _activeSourceId.asStateFlow()

    private val _categories = MutableStateFlow(DemoMockSource.categories)
    val categories: StateFlow<List<CmsClass>> = _categories.asStateFlow()

    private val _activeTypeId = MutableStateFlow("")
    val activeTypeId: StateFlow<String> = _activeTypeId.asStateFlow()

    private val _homeItems = MutableStateFlow<List<VodItem>>(emptyList())
    val homeItems: StateFlow<List<VodItem>> = _homeItems.asStateFlow()

    private val _isHomeLoading = MutableStateFlow(false)
    val isHomeLoading: StateFlow<Boolean> = _isHomeLoading.asStateFlow()

    private val _homePage = MutableStateFlow(1)
    private val _hasMore = MutableStateFlow(true)
    val hasMore: StateFlow<Boolean> = _hasMore.asStateFlow()

    private val _homeError = MutableStateFlow<String?>(null)
    val homeError: StateFlow<String?> = _homeError.asStateFlow()

    private val _searchResults = MutableStateFlow<List<VodItem>>(emptyList())
    val searchResults: StateFlow<List<VodItem>> = _searchResults.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val _searchHistory = MutableStateFlow(store.loadSearchHistory())
    val searchHistory: StateFlow<List<String>> = _searchHistory.asStateFlow()

    private val _history = MutableStateFlow(store.loadHistory())
    val history: StateFlow<List<WatchHistoryEntry>> = _history.asStateFlow()

    private val _favorites = MutableStateFlow(store.loadFavorites())
    val favorites: StateFlow<List<FavoriteEntry>> = _favorites.asStateFlow()

    private val _detailVod = MutableStateFlow<VodItem?>(null)
    val detailVod: StateFlow<VodItem?> = _detailVod.asStateFlow()

    private val _isDetailLoading = MutableStateFlow(false)
    val isDetailLoading: StateFlow<Boolean> = _isDetailLoading.asStateFlow()

    init {
        loadHome(typeId = "", page = 1, append = false)
    }

    fun getActiveSource(): VideoSource {
        return _sources.value.find { it.id == _activeSourceId.value }
            ?: _sources.value.firstOrNull()
            ?: DemoMockSource.defaultSource
    }

    fun selectSource(sourceId: String) {
        _activeSourceId.value = sourceId
        _activeTypeId.value = ""
        loadHome(typeId = "", page = 1, append = false)
    }

    fun selectCategory(typeId: String) {
        if (_activeTypeId.value == typeId && _homeItems.value.isNotEmpty()) return
        _activeTypeId.value = typeId
        loadHome(typeId = typeId, page = 1, append = false)
    }

    fun loadMoreHome() {
        if (_isHomeLoading.value || !_hasMore.value) return
        loadHome(typeId = _activeTypeId.value, page = _homePage.value + 1, append = true)
    }

    private fun loadHome(typeId: String, page: Int, append: Boolean) {
        val source = getActiveSource()
        viewModelScope.launch {
            _isHomeLoading.value = true
            _homeError.value = null
            repository.fetchVodList(source, typeId, page)
                .onSuccess { (items, cats) ->
                    if (cats.isNotEmpty()) _categories.value = cats
                    _homeItems.value = if (append) (_homeItems.value + items).distinctBy { "${it.sourceId}_${it.vodId}" } else items
                    _homePage.value = page
                    _hasMore.value = items.isNotEmpty()
                }
                .onFailure { e ->
                    _homeError.value = e.message ?: "请求数据源失败"
                    if (!append) _homeItems.value = emptyList()
                }
            _isHomeLoading.value = false
        }
    }

    fun search(keyword: String) {
        val q = keyword.trim()
        if (q.isEmpty()) return
        val nextHistory = (listOf(q) + _searchHistory.value.filterNot { it == q }).take(12)
        _searchHistory.value = nextHistory
        store.saveSearchHistory(nextHistory)

        viewModelScope.launch {
            _isSearching.value = true
            _searchResults.value = repository.searchAllSources(_sources.value, q)
            _isSearching.value = false
        }
    }

    fun clearSearchHistory() {
        _searchHistory.value = emptyList()
        store.saveSearchHistory(emptyList())
    }

    fun loadDetail(sourceId: String, vodId: String) {
        val source = _sources.value.find { it.id == sourceId } ?: DemoMockSource.defaultSource
        viewModelScope.launch {
            _isDetailLoading.value = true
            _detailVod.value = repository.fetchDetail(source, vodId).getOrNull()
            _isDetailLoading.value = false
        }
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
    }

    fun isFavorite(sourceId: String, vodId: String): Boolean {
        return _favorites.value.any { it.sourceId == sourceId && it.vodId == vodId }
    }

    fun toggleFavorite(vod: VodItem) {
        val exists = isFavorite(vod.sourceId, vod.vodId)
        val next = if (exists) {
            _favorites.value.filterNot { it.sourceId == vod.sourceId && it.vodId == vod.vodId }
        } else {
            listOf(
                FavoriteEntry(
                    sourceId = vod.sourceId,
                    sourceName = vod.sourceName,
                    vodId = vod.vodId,
                    vodName = vod.vodName,
                    vodPic = vod.vodPic,
                    vodRemarks = vod.vodRemarks,
                    vodYear = vod.vodYear
                )
            ) + _favorites.value
        }
        _favorites.value = next
        store.saveFavorites(next)
    }

    fun addSource(name: String, apiUrl: String) {
        val cleanUrl = apiUrl.trim().trimEnd('/')
        if (name.isBlank() || cleanUrl.isBlank()) return
        val newSrc = VideoSource(
            id = "custom_${UUID.randomUUID().toString().take(8)}",
            name = name.trim(),
            apiUrl = cleanUrl,
            enabled = true,
            isMock = false
        )
        val next = _sources.value + newSrc
        _sources.value = next
        store.saveSources(next)
    }

    fun importSourcesJson(rawJson: String): Result<Int> {
        return CmsParser.parseBatchSourcesJson(rawJson).map { imported ->
            val existingUrls = _sources.value.map { it.apiUrl.lowercase() }.toSet()
            val unique = imported.filterNot { it.apiUrl.lowercase() in existingUrls }
            val next = _sources.value + unique
            _sources.value = next
            store.saveSources(next)
            unique.size
        }
    }

    fun toggleSourceEnabled(sourceId: String, enabled: Boolean) {
        val next = _sources.value.map {
            if (it.id == sourceId) it.copy(enabled = enabled) else it
        }
        _sources.value = next
        store.saveSources(next)
    }

    fun deleteSource(sourceId: String) {
        if (_sources.value.size <= 1) return
        val next = _sources.value.filterNot { it.id == sourceId }
        _sources.value = next
        store.saveSources(next)
        if (_activeSourceId.value == sourceId) {
            _activeSourceId.value = next.first().id
            loadHome("", 1, false)
        }
    }

    fun pingSource(sourceId: String) {
        val target = _sources.value.find { it.id == sourceId } ?: return
        viewModelScope.launch {
            _sources.value = _sources.value.map {
                if (it.id == sourceId) it.copy(status = "testing") else it
            }
            val ms = repository.pingSource(target)
            _sources.value = _sources.value.map {
                if (it.id == sourceId) {
                    it.copy(
                        latencyMs = ms,
                        status = if (ms != null) "online" else "timeout"
                    )
                } else it
            }
            store.saveSources(_sources.value)
        }
    }
}
