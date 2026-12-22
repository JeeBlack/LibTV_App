package com.libreplay.app.data.network

import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 短期内存 DNS 缓存：减少连续拉取 M3U8/TS 切片与多源测速时的重复 DNS 解析耗时。
 */
object CachingDns : Dns {
    private const val TTL_MS = 5 * 60 * 1000L
    private data class Entry(val addresses: List<InetAddress>, val expiresAtMs: Long)
    private val cache = ConcurrentHashMap<String, Entry>()

    override fun lookup(hostname: String): List<InetAddress> {
        val now = System.currentTimeMillis()
        cache[hostname]?.takeIf { it.expiresAtMs > now && it.addresses.isNotEmpty() }?.let {
            return it.addresses
        }
        val resolved = Dns.SYSTEM.lookup(hostname)
        if (resolved.isNotEmpty()) {
            if (cache.size > 128) cache.clear()
            cache[hostname] = Entry(resolved, now + TTL_MS)
        }
        return resolved
    }
}

/**
 * 为 Media3 ExoPlayer 提供现代化 OkHttp 数据源客户端：
 * - 大容量连接池复用视频 CDN 的 TCP/TLS 连接
 * - 短期内存 DNS 缓存减少分片解析延迟
 * - 较快连接超时（8s）便于死节点快速失败与自动切线
 * - 支持 M3U8 插播广告智能过滤
 */
object PlayerHttpClient {

    const val MOBILE_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"

    private val adFilterFlag = AtomicBoolean(true)

    fun setAdFilterEnabled(enabled: Boolean) {
        adFilterFlag.set(enabled)
    }

    fun isAdFilterEnabled(): Boolean = adFilterFlag.get()

    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(CachingDns)
            .connectionPool(ConnectionPool(16, 5, TimeUnit.MINUTES))
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .addInterceptor(M3u8AdFilterInterceptor { adFilterFlag.get() })
            .build()
    }
}

/**
 * 轻量安全的 M3U8 插播广告过滤拦截器：
 * 1) 仅当开启广告过滤且响应为 M3U8 播放列表时执行；
 * 2) 仅处理含 `#EXT-X-DISCONTINUITY` 的媒体分片列表（跳过 Master Playlist）；
 * 3) 识别并移除明显的短时长/异路径插播广告段，若无法安全判定则原样透传避免误伤正片。
 */
class M3u8AdFilterInterceptor(
    private val isEnabled: () -> Boolean
) : Interceptor {

    private val adPathPattern = Regex(
        "(?i)(/ad/|/ads/|adjump|advert|guanggao|promo[_-]?ad|sponsor)"
    )

    override fun intercept(chain: Interceptor.Chain): Response {
        val originalReq = chain.request()
        val reqBuilder = originalReq.newBuilder()
        if (originalReq.header("User-Agent").isNullOrBlank()) {
            reqBuilder.header("User-Agent", PlayerHttpClient.MOBILE_USER_AGENT)
        }
        if (originalReq.header("Accept").isNullOrBlank()) {
            reqBuilder.header("Accept", "*/*")
        }

        val response = chain.proceed(reqBuilder.build())
        if (!isEnabled() || !response.isSuccessful) return response

        val urlLower = originalReq.url.toString().lowercase()
        val contentType = response.header("Content-Type")?.lowercase().orEmpty()
        val looksLikeM3u8 = urlLower.contains(".m3u8") ||
            contentType.contains("mpegurl") ||
            contentType.contains("vnd.apple.mpegurl")
        if (!looksLikeM3u8) return response

        val body = response.body ?: return response
        val raw = runCatching { body.string() }.getOrNull() ?: return response
        val filtered = runCatching { filterM3u8Playlist(raw) }.getOrDefault(raw)

        val mediaType = body.contentType() ?: "application/vnd.apple.mpegurl".toMediaTypeOrNull()
        return response.newBuilder()
            .body(filtered.toResponseBody(mediaType))
            .removeHeader("Content-Length")
            .build()
    }

    internal fun filterM3u8Playlist(playlist: String): String {
        if (!playlist.contains("#EXTINF:") || !playlist.contains("#EXT-X-DISCONTINUITY")) {
            return playlist
        }
        // 不处理 Master Playlist
        if (playlist.contains("#EXT-X-STREAM-INF")) return playlist

        val lines = playlist.lines()
        val headerLines = mutableListOf<String>()
        val footerLines = mutableListOf<String>()

        data class SegmentBlock(
            val lines: MutableList<String> = mutableListOf(),
            var durationSec: Double = 0.0,
            val uris: MutableList<String> = mutableListOf(),
            var hasExplicitAdUri: Boolean = false
        )

        val blocks = mutableListOf<SegmentBlock>()
        var currentBlock: SegmentBlock? = null
        var inBody = false
        var lastExtInfDuration = 0.0

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line == "#EXT-X-ENDLIST") {
                footerLines.add(rawLine)
                continue
            }
            if (!inBody) {
                if (line.startsWith("#EXTINF:") || line.startsWith("#EXT-X-DISCONTINUITY") || line.startsWith("#EXT-X-KEY")) {
                    inBody = true
                    currentBlock = SegmentBlock()
                    blocks.add(currentBlock)
                } else {
                    headerLines.add(rawLine)
                    continue
                }
            }

            if (line == "#EXT-X-DISCONTINUITY") {
                currentBlock = SegmentBlock()
                blocks.add(currentBlock)
                continue
            }

            val block = currentBlock ?: SegmentBlock().also {
                currentBlock = it
                blocks.add(it)
            }
            block.lines.add(rawLine)

            if (line.startsWith("#EXTINF:")) {
                lastExtInfDuration = line.removePrefix("#EXTINF:")
                    .substringBefore(',')
                    .trim()
                    .toDoubleOrNull() ?: 0.0
                block.durationSec += lastExtInfDuration
            } else if (line.isNotEmpty() && !line.startsWith("#")) {
                block.uris.add(line)
                if (adPathPattern.containsMatchIn(line)) {
                    block.hasExplicitAdUri = true
                }
            }
        }

        val nonEmptyBlocks = blocks.filter { it.uris.isNotEmpty() }
        if (nonEmptyBlocks.size <= 1) return playlist

        // 找到最长主内容区块的 URL 前缀特征
        val mainBlock = nonEmptyBlocks.maxByOrNull { it.durationSec } ?: return playlist
        val mainPrefix = extractUriPrefix(mainBlock.uris.firstOrNull().orEmpty())

        val keptBlocks = nonEmptyBlocks.filterIndexed { idx, block ->
            if (block === mainBlock) return@filterIndexed true
            if (block.hasExplicitAdUri) return@filterIndexed false

            val blockPrefix = extractUriPrefix(block.uris.firstOrNull().orEmpty())
            val isDifferentOriginOrDir = mainPrefix.isNotEmpty() &&
                blockPrefix.isNotEmpty() &&
                blockPrefix != mainPrefix

            // 中间插播的短广告段（通常 5~40 秒，且路径前缀与主片不一致）
            val isShortInterstitial = block.durationSec in 1.0..45.0 &&
                isDifferentOriginOrDir &&
                (idx > 0 || mainBlock.durationSec > 180.0)

            !isShortInterstitial
        }

        if (keptBlocks.isEmpty() || keptBlocks.size == nonEmptyBlocks.size) return playlist

        return buildString {
            headerLines.forEach { appendLine(it) }
            keptBlocks.forEachIndexed { idx, block ->
                if (idx > 0) appendLine("#EXT-X-DISCONTINUITY")
                block.lines.forEach { appendLine(it) }
            }
            footerLines.forEach { appendLine(it) }
        }
    }

    private fun extractUriPrefix(uri: String): String {
        val clean = uri.substringBefore('?').trim()
        val slash = clean.lastIndexOf('/')
        return if (slash > 0) clean.substring(0, slash) else ""
    }
}
