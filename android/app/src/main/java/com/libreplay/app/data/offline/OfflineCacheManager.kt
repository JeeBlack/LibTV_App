package com.libreplay.app.data.offline

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import com.libreplay.app.data.model.OfflineDownloadItem
import com.libreplay.app.data.model.OfflineDownloadMeta
import com.libreplay.app.data.model.OfflineDownloadState
import com.libreplay.app.data.network.PlayerHttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * 全局唯一的 Media3 离线缓存与下载管理中心（严格单例，杜绝 SimpleCache 文件夹锁冲突）：
 * - 独立离线目录：`filesDir/media3_offline_cache` + `NoOpCacheEvictor()`，防止用户离线视频被自动淘汰；
 * - 统一 `DefaultHttpDataSource.Factory`：保持与在线播放一致的 User-Agent 与跨协议重定向；
 * - 统一 `CacheDataSource.Factory`：供 ExoPlayer 读本地缓存 + 回源网络流，禁用边播边写磁盘；
 * - 响应式状态流：事件监听 + 按需 1s 轮询（仅在有活跃下载任务时运行），零空闲耗电。
 */
@OptIn(UnstableApi::class)
object OfflineCacheManager {

    private const val OFFLINE_CACHE_DIR = "media3_offline_cache"
    private const val MAX_PARALLEL_DOWNLOADS = 2
    private const val PROGRESS_POLL_INTERVAL_MS = 1_000L

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var databaseProvider: StandaloneDatabaseProvider? = null

    @Volatile
    private var simpleCache: SimpleCache? = null

    @Volatile
    private var httpDataSourceFactory: DefaultHttpDataSource.Factory? = null

    @Volatile
    private var downloadManager: DownloadManager? = null

    @Volatile
    private var playbackCacheDataSourceFactory: CacheDataSource.Factory? = null

    @Volatile
    private var downloadCacheMap: Map<String, Download> = emptyMap()
    private val snapshotSeq = AtomicLong(0L)

    private val _downloads = MutableStateFlow<List<OfflineDownloadItem>>(emptyList())
    val downloads: StateFlow<List<OfflineDownloadItem>> = _downloads.asStateFlow()

    private val _downloadsById = MutableStateFlow<Map<String, OfflineDownloadItem>>(emptyMap())
    val downloadsById: StateFlow<Map<String, OfflineDownloadItem>> = _downloadsById.asStateFlow()

    private val _hasActiveDownloads = MutableStateFlow(false)
    val hasActiveDownloads: StateFlow<Boolean> = _hasActiveDownloads.asStateFlow()

    private var pollJob: Job? = null

    fun buildContentId(vodId: String, streamUrl: String): String {
        val safeVod = vodId.trim().ifEmpty { "vod" }
        val urlHash = streamUrl.trim().hashCode().toUInt().toString(16)
        return "${safeVod}_${urlHash}"
    }

    fun ensureInitialized(context: Context) {
        getDownloadManager(context)
    }

    private fun getDatabaseProvider(context: Context): StandaloneDatabaseProvider {
        databaseProvider?.let { return it }
        return synchronized(this) {
            databaseProvider ?: StandaloneDatabaseProvider(context.applicationContext).also {
                databaseProvider = it
            }
        }
    }

    fun getOfflineCache(context: Context): SimpleCache {
        simpleCache?.let { return it }
        return synchronized(this) {
            simpleCache ?: run {
                val appContext = context.applicationContext
                val cacheDir = File(appContext.filesDir, OFFLINE_CACHE_DIR)
                if (!cacheDir.exists()) cacheDir.mkdirs()
                SimpleCache(cacheDir, NoOpCacheEvictor(), getDatabaseProvider(appContext)).also {
                    simpleCache = it
                }
            }
        }
    }

    fun getHttpDataSourceFactory(): DefaultHttpDataSource.Factory {
        httpDataSourceFactory?.let { return it }
        return synchronized(this) {
            httpDataSourceFactory ?: DefaultHttpDataSource.Factory()
                .setUserAgent(PlayerHttpClient.MOBILE_USER_AGENT)
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(10_000)
                .setReadTimeoutMs(15_000)
                .also { httpDataSourceFactory = it }
        }
    }

    /**
     * 供 ExoPlayer 统一使用的离线+在线共源 DataSource.Factory：
     * - 命中本地离线缓存时零流量秒播（断网可用）；
     * - 未命中时自动走上游 HTTP 网络流；
     * - `setCacheWriteDataSinkFactory(null)` 禁止边播边写磁盘，仅由 DownloadManager 写入。
     */
    fun getPlaybackDataSourceFactory(context: Context): CacheDataSource.Factory {
        playbackCacheDataSourceFactory?.let { return it }
        return synchronized(this) {
            playbackCacheDataSourceFactory ?: CacheDataSource.Factory()
                .setCache(getOfflineCache(context))
                .setUpstreamDataSourceFactory(getHttpDataSourceFactory())
                .setCacheWriteDataSinkFactory(null)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                .also { playbackCacheDataSourceFactory = it }
        }
    }

    fun getDownloadManager(context: Context): DownloadManager {
        if (appContext == null) {
            appContext = context.applicationContext
        }
        downloadManager?.let { return it }
        return synchronized(this) {
            downloadManager ?: run {
                val appCtx = context.applicationContext
                appContext = appCtx
                val db = getDatabaseProvider(appCtx)
                val cache = getOfflineCache(appCtx)
                val upstream = getHttpDataSourceFactory()
                val executor = Executors.newFixedThreadPool(6)

                DownloadManager(appCtx, db, cache, upstream, executor).apply {
                    maxParallelDownloads = MAX_PARALLEL_DOWNLOADS
                    minRetryCount = 3
                    addListener(downloadListener)
                }.also { manager ->
                    downloadManager = manager
                    scope.launch {
                        refreshSnapshot(manager)
                        syncPolling(manager)
                    }
                }
            }
        }
    }

    private val downloadListener = object : DownloadManager.Listener {
        override fun onInitialized(downloadManager: DownloadManager) {
            scope.launch {
                resumePendingDownloadsIfNeeded(downloadManager)
                refreshSnapshot(downloadManager)
                syncPolling(downloadManager)
            }
        }

        override fun onDownloadsPausedChanged(
            downloadManager: DownloadManager,
            downloadsPaused: Boolean
        ) {
            scope.launch {
                refreshSnapshot(downloadManager)
                syncPolling(downloadManager)
            }
        }

        override fun onWaitingForRequirementsChanged(
            downloadManager: DownloadManager,
            waitingForRequirements: Boolean
        ) {
            scope.launch {
                if (!waitingForRequirements) {
                    resumePendingDownloadsIfNeeded(downloadManager)
                }
                refreshSnapshot(downloadManager)
                syncPolling(downloadManager)
            }
        }

        override fun onDownloadChanged(
            downloadManager: DownloadManager,
            download: Download,
            finalException: Exception?
        ) {
            scope.launch {
                refreshSnapshot(downloadManager)
                syncPolling(downloadManager)
            }
        }

        override fun onDownloadRemoved(downloadManager: DownloadManager, download: Download) {
            downloadCacheMap = downloadCacheMap - download.request.id
            scope.launch {
                refreshSnapshot(downloadManager)
                syncPolling(downloadManager)
            }
        }

        override fun onIdle(downloadManager: DownloadManager) {
            scope.launch {
                refreshSnapshot(downloadManager)
                syncPolling(downloadManager)
            }
        }
    }

    /**
     * 添加或重试离线下载任务：直接复用影片解析出的 .m3u8 / .mp4 直链。
     */
    fun enqueueDownload(context: Context, meta: OfflineDownloadMeta): String {
        val appCtx = context.applicationContext
        val manager = getDownloadManager(appCtx)
        val cleanUrl = meta.streamUrl.trim()
        if (cleanUrl.isEmpty()) return ""
        val contentId = buildContentId(meta.vodId, cleanUrl)
        val cleanMeta = meta.copy(streamUrl = cleanUrl)
        val dataBytes = json.encodeToString(cleanMeta).toByteArray(Charsets.UTF_8)

        val builder = DownloadRequest.Builder(contentId, Uri.parse(cleanUrl))
            .setData(dataBytes)
        if (isHlsUrl(cleanUrl)) {
            builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        }
        val request = builder.build()

        if (manager.downloadsPaused) {
            runCatching {
                DownloadService.sendResumeDownloads(
                    appCtx,
                    VideoDownloadService::class.java,
                    /* foreground = */ false
                )
            }.onFailure {
                runCatching { manager.resumeDownloads() }
            }
        }

        runCatching {
            DownloadService.sendAddDownload(
                appCtx,
                VideoDownloadService::class.java,
                request,
                /* foreground = */ false
            )
        }.onFailure {
            runCatching {
                DownloadService.sendAddDownload(
                    appCtx,
                    VideoDownloadService::class.java,
                    request,
                    /* foreground = */ true
                )
            }.onFailure {
                runCatching {
                    manager.resumeDownloads()
                    manager.addDownload(request)
                }
            }
        }
        return contentId
    }

    /**
     * 移除单个离线任务并同步释放 SimpleCache 中对应切片文件。
     */
    fun removeDownload(context: Context, contentId: String) {
        val appCtx = context.applicationContext
        val manager = getDownloadManager(appCtx)
        runCatching {
            DownloadService.sendRemoveDownload(
                appCtx,
                VideoDownloadService::class.java,
                contentId,
                /* foreground = */ false
            )
        }.onFailure {
            runCatching { manager.removeDownload(contentId) }
        }
    }

    /**
     * 清空全部离线缓存任务与磁盘切片。
     */
    fun removeAllDownloads(context: Context) {
        val appCtx = context.applicationContext
        val manager = getDownloadManager(appCtx)
        runCatching {
            DownloadService.sendRemoveAllDownloads(
                appCtx,
                VideoDownloadService::class.java,
                /* foreground = */ false
            )
        }.onFailure {
            runCatching { manager.removeAllDownloads() }
        }
    }

    /**
     * 按 vodId + streamUrl 查找已存在的 Media3 Download 对象（用于离线无缝秒播）。
     */
    fun findDownload(context: Context, vodId: String, streamUrl: String): Download? {
        val cleanUrl = streamUrl.trim()
        if (cleanUrl.isEmpty()) return null
        val manager = getDownloadManager(context)
        val contentId = buildContentId(vodId, cleanUrl)

        manager.currentDownloads.firstOrNull {
            it.request.id == contentId && it.state != Download.STATE_REMOVING
        }?.let { return it }

        val snapshot = downloadCacheMap
        snapshot[contentId]?.takeIf { it.state != Download.STATE_REMOVING }?.let { return it }

        runCatching { manager.downloadIndex.getDownload(contentId) }
            .getOrNull()
            ?.takeIf { it.state != Download.STATE_REMOVING }
            ?.let { return it }

        manager.currentDownloads.firstOrNull {
            it.request.uri.toString().trim() == cleanUrl && it.state != Download.STATE_REMOVING
        }?.let { return it }

        snapshot.values.firstOrNull {
            it.request.uri.toString().trim() == cleanUrl && it.state != Download.STATE_REMOVING
        }?.let { return it }

        return null
    }

    fun findItemForEpisode(
        byId: Map<String, OfflineDownloadItem>,
        vodId: String,
        streamUrl: String
    ): OfflineDownloadItem? {
        val cleanUrl = streamUrl.trim()
        if (cleanUrl.isEmpty()) return null
        val contentId = buildContentId(vodId, cleanUrl)
        byId[contentId]?.let { return it }
        return byId.values.firstOrNull { it.meta.streamUrl.trim() == cleanUrl }
    }

    private fun isHlsUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains(".m3u8") || lower.contains("format=m3u8")
    }

    private fun isActivelyTransferring(manager: DownloadManager): Boolean {
        if (manager.downloadsPaused || manager.isWaitingForRequirements) return false
        return manager.currentDownloads.any {
            it.state == Download.STATE_DOWNLOADING ||
                it.state == Download.STATE_QUEUED ||
                it.state == Download.STATE_RESTARTING
        }
    }

    private fun resumePendingDownloadsIfNeeded(manager: DownloadManager) {
        if (!manager.downloadsPaused || manager.isWaitingForRequirements) return
        val hasPending = manager.currentDownloads.any {
            it.state == Download.STATE_QUEUED ||
                it.state == Download.STATE_DOWNLOADING ||
                it.state == Download.STATE_RESTARTING
        }
        if (!hasPending) return
        val ctx = appContext ?: return
        runCatching {
            DownloadService.sendResumeDownloads(
                ctx,
                VideoDownloadService::class.java,
                /* foreground = */ false
            )
        }.onFailure {
            runCatching { manager.resumeDownloads() }
        }
    }

    private fun syncPolling(manager: DownloadManager) {
        if (isActivelyTransferring(manager)) {
            if (pollJob?.isActive != true) {
                pollJob = scope.launch {
                    while (isActive) {
                        delay(PROGRESS_POLL_INTERVAL_MS)
                        val activeNow = isActivelyTransferring(manager)
                        refreshSnapshot(manager)
                        if (!activeNow) break
                    }
                }
            }
        } else {
            pollJob?.cancel()
            pollJob = null
        }
    }

    private suspend fun refreshSnapshot(manager: DownloadManager) {
        val version = snapshotSeq.incrementAndGet()
        val indexedList = withContext(Dispatchers.IO) {
            readAllIndexedDownloads(manager)
        }
        // 丢弃乱序返回的旧快照，保证 StateFlow 永远反映最新进度与状态
        if (version < snapshotSeq.get()) return

        val merged = LinkedHashMap<String, Download>(indexedList.size)
        for (dl in indexedList) {
            merged[dl.request.id] = dl
        }
        // 使用内存态 currentDownloads 覆盖，确保获取实时的 percentDownloaded / bytesDownloaded
        for (active in manager.currentDownloads) {
            merged[active.request.id] = active
        }

        downloadCacheMap = merged

        val uiItems = merged.values
            .filter { it.state != Download.STATE_REMOVING }
            .map { dl -> dl.toUiItem() }
            .sortedWith(
                compareByDescending<OfflineDownloadItem> { it.isActive }
                    .thenByDescending { it.updatedAtMs }
            )

        _downloads.value = uiItems
        _downloadsById.value = uiItems.associateBy { it.contentId }
        _hasActiveDownloads.value = uiItems.any { it.isActive }
    }

    private fun readAllIndexedDownloads(manager: DownloadManager): List<Download> {
        val list = mutableListOf<Download>()
        runCatching {
            manager.downloadIndex.getDownloads().use { cursor ->
                while (cursor.moveToNext()) {
                    list.add(cursor.download)
                }
            }
        }
        return list
    }

    private fun Download.toUiItem(): OfflineDownloadItem {
        val parsedMeta = decodeMeta(request)
        val uiState = when (state) {
            Download.STATE_QUEUED -> OfflineDownloadState.QUEUED
            Download.STATE_DOWNLOADING, Download.STATE_RESTARTING -> OfflineDownloadState.DOWNLOADING
            Download.STATE_COMPLETED -> OfflineDownloadState.COMPLETED
            Download.STATE_FAILED -> OfflineDownloadState.FAILED
            Download.STATE_STOPPED -> OfflineDownloadState.STOPPED
            Download.STATE_REMOVING -> OfflineDownloadState.REMOVING
            else -> OfflineDownloadState.QUEUED
        }
        val rawPercent = percentDownloaded
        val safePercent = when {
            uiState == OfflineDownloadState.COMPLETED -> 100f
            rawPercent == C.PERCENTAGE_UNSET.toFloat() || rawPercent.isNaN() || rawPercent < 0f -> {
                if (contentLength > 0L && bytesDownloaded > 0L) {
                    (bytesDownloaded.toFloat() * 100f / contentLength.toFloat()).coerceIn(0f, 99f)
                } else {
                    0f
                }
            }
            else -> rawPercent.coerceIn(0f, 100f)
        }
        return OfflineDownloadItem(
            contentId = request.id,
            meta = parsedMeta,
            state = uiState,
            percentDownloaded = safePercent,
            bytesDownloaded = bytesDownloaded.coerceAtLeast(0L),
            contentLength = contentLength,
            failureReason = failureReason,
            updatedAtMs = updateTimeMs
        )
    }

    private fun decodeMeta(request: DownloadRequest): OfflineDownloadMeta {
        val bytes = request.data
        if (bytes.isNotEmpty()) {
            runCatching {
                return json.decodeFromString<OfflineDownloadMeta>(String(bytes, Charsets.UTF_8))
            }
        }
        return OfflineDownloadMeta(
            vodId = request.id,
            vodName = "离线视频",
            episodeTitle = "本地缓存",
            streamUrl = request.uri.toString()
        )
    }
}
