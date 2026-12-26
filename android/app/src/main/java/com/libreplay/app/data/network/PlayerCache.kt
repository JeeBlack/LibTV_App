package com.libreplay.app.data.network

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.io.File

/**
 * Media3 本地磁盘缓存管理器（256MB LRU 自动淘汰）+ 下一集静默预热器：
 * - `.m3u8` 索引直连网络（确保广告过滤开关实时生效、规避时效签名过期）；
 * - `.ts` / `.m4s` / `.mp4` 媒体分片走 SimpleCache，实现拖动回看/重进/切集秒开；
 * - 磁盘缓存异常时通过 FLAG_IGNORE_CACHE_ON_ERROR 自动无感回退网络直连。
 */
@OptIn(UnstableApi::class)
object PlayerCache {

    private const val MAX_CACHE_BYTES = 256L * 1024L * 1024L
    private const val PREFETCH_MAX_BYTES = 3L * 1024L * 1024L
    private const val PREFETCH_SEGMENTS_LIMIT = 2

    @Volatile
    private var simpleCache: SimpleCache? = null

    private fun getOrCreateCache(context: Context): SimpleCache? {
        simpleCache?.let { return it }
        return synchronized(this) {
            simpleCache ?: runCatching {
                val appContext = context.applicationContext
                val dir = File(appContext.cacheDir, "media3_video_cache")
                if (!dir.exists()) dir.mkdirs()
                val evictor = LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES)
                val dbProvider = StandaloneDatabaseProvider(appContext)
                SimpleCache(dir, evictor, dbProvider)
            }.getOrNull()?.also { simpleCache = it }
        }
    }

    private fun createUpstreamFactory(): OkHttpDataSource.Factory {
        return OkHttpDataSource.Factory(PlayerHttpClient.okHttpClient)
            .setUserAgent(PlayerHttpClient.MOBILE_USER_AGENT)
    }

    fun buildDataSourceFactory(context: Context): DataSource.Factory {
        val upstreamFactory = createUpstreamFactory()
        val cache = getOrCreateCache(context) ?: return upstreamFactory
        val cacheFactory = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstreamFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        return SmartCacheRoutingDataSourceFactory(upstreamFactory, cacheFactory)
    }

    /**
     * 静默预加载下一集的索引与前 1~2 个分片到本地缓存（总上限 3MB，避免占用过多带宽/流量）。
     */
    suspend fun prefetchEpisode(context: Context, episodeUrl: String) = withContext(Dispatchers.IO) {
        if (episodeUrl.isBlank()) return@withContext
        val cache = getOrCreateCache(context) ?: return@withContext
        val cacheFactory = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(createUpstreamFactory())
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        try {
            if (episodeUrl.contains(".m3u8", ignoreCase = true)) {
                val (mediaPlaylist, baseUrl) = fetchResolvedMediaPlaylist(episodeUrl) ?: return@withContext
                val segments = extractInitialSegments(mediaPlaylist, baseUrl, PREFETCH_SEGMENTS_LIMIT)
                var remaining = PREFETCH_MAX_BYTES
                for (segUrl in segments) {
                    currentCoroutineContext().ensureActive()
                    if (remaining <= 0L) break
                    val loaded = cacheRange(cacheFactory, segUrl, remaining)
                    remaining -= loaded
                }
            } else {
                // MP4 等单文件流：仅预热前 1.5MB（含 moov/首段画面）
                cacheRange(cacheFactory, episodeUrl, 1_536L * 1024L)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            // 预加载失败静默忽略，不影响当前播放
        }
    }

    private fun fetchResolvedMediaPlaylist(url: String): Pair<String, HttpUrl>? {
        val first = fetchPlaylistText(url) ?: return null
        val (text, finalUrl) = first
        if (!text.contains("#EXT-X-STREAM-INF")) {
            return text to finalUrl
        }
        // Master Playlist：取第一个可用子码率索引继续解析
        val lines = text.lines()
        for (i in lines.indices) {
            if (lines[i].trim().startsWith("#EXT-X-STREAM-INF")) {
                val nextUri = lines.drop(i + 1)
                    .map { it.trim() }
                    .firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
                if (!nextUri.isNullOrBlank()) {
                    val resolved = finalUrl.resolve(nextUri)?.toString() ?: continue
                    return fetchPlaylistText(resolved)
                }
            }
        }
        return null
    }

    private fun fetchPlaylistText(url: String): Pair<String, HttpUrl>? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", PlayerHttpClient.MOBILE_USER_AGENT)
            .header("Accept", "*/*")
            .build()
        return PlayerHttpClient.okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body?.string().orEmpty()
            if (body.isBlank()) return null
            body to resp.request.url
        }
    }

    private fun extractInitialSegments(playlist: String, baseUrl: HttpUrl, limit: Int): List<String> {
        val result = mutableListOf<String>()
        var expectUri = false
        for (rawLine in playlist.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXTINF:")) {
                expectUri = true
            } else if (expectUri && !line.startsWith("#")) {
                expectUri = false
                val resolved = baseUrl.resolve(line)?.toString()
                    ?: line.toHttpUrlOrNull()?.toString()
                if (!resolved.isNullOrBlank()) {
                    result.add(resolved)
                    if (result.size >= limit) break
                }
            }
        }
        return result
    }

    private suspend fun cacheRange(
        cacheFactory: CacheDataSource.Factory,
        url: String,
        maxBytes: Long
    ): Long {
        if (maxBytes <= 0L) return 0L
        val dataSource = cacheFactory.createDataSource()
        val dataSpec = DataSpec.Builder()
            .setUri(Uri.parse(url))
            .setPosition(0L)
            .setLength(maxBytes)
            .build()
        val buffer = ByteArray(32 * 1024)
        var totalRead = 0L
        try {
            dataSource.open(dataSpec)
            while (totalRead < maxBytes) {
                currentCoroutineContext().ensureActive()
                val toRead = minOf(buffer.size.toLong(), maxBytes - totalRead).toInt()
                val read = dataSource.read(buffer, 0, toRead)
                if (read == C.RESULT_END_OF_INPUT || read <= 0) break
                totalRead += read
            }
        } finally {
            runCatching { dataSource.close() }
        }
        return totalRead
    }
}

@OptIn(UnstableApi::class)
private class SmartCacheRoutingDataSourceFactory(
    private val upstreamFactory: DataSource.Factory,
    private val cacheFactory: DataSource.Factory
) : DataSource.Factory {
    override fun createDataSource(): DataSource {
        return SmartCacheRoutingDataSource(
            upstream = upstreamFactory.createDataSource(),
            cached = cacheFactory.createDataSource()
        )
    }
}

@OptIn(UnstableApi::class)
private class SmartCacheRoutingDataSource(
    private val upstream: DataSource,
    private val cached: DataSource
) : DataSource {

    private var active: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        upstream.addTransferListener(transferListener)
        cached.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val uriLower = dataSpec.uri.toString().lowercase()
        val isManifest = uriLower.contains(".m3u8") ||
            uriLower.contains("manifest") ||
            uriLower.contains("playlist")
        val target = if (isManifest) upstream else cached
        active = target
        return target.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        return active?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT
    }

    override fun getUri(): Uri? = active?.uri

    override fun getResponseHeaders(): Map<String, List<String>> {
        return active?.responseHeaders ?: emptyMap()
    }

    override fun close() {
        try {
            active?.close()
        } finally {
            active = null
        }
    }
}
