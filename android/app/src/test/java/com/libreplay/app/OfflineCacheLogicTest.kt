package com.libreplay.app

import com.libreplay.app.data.model.OfflineDownloadItem
import com.libreplay.app.data.model.OfflineDownloadMeta
import com.libreplay.app.data.model.OfflineDownloadState
import com.libreplay.app.data.model.PlayerSettings
import com.libreplay.app.data.model.formatByteSize
import com.libreplay.app.data.offline.OfflineCacheManager
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 改造一：Media3 原生离线缓存架构与模型纯 Kotlin 单元测试。
 * 不依赖 Android Context / Uri.parse，可在本地 JVM 环境独立执行。
 */
class OfflineCacheLogicTest {

    private val compatJson = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    private fun sampleMeta(
        vodId: String = "vod1001",
        vodName: String = "三体",
        episodeTitle: String = "第01集",
        streamUrl: String = "https://cdn.example.com/hls/santi/ep01/index.m3u8"
    ): OfflineDownloadMeta {
        return OfflineDownloadMeta(
            vodId = vodId,
            vodName = vodName,
            vodPic = "https://img.example.com/posters/santi.jpg",
            episodeTitle = episodeTitle,
            streamUrl = streamUrl,
            sourceId = "src_main",
            sourceName = "蓝光主线路",
            episodeIndex = 0,
            routeName = "HLS极速"
        )
    }

    private fun sampleItem(
        contentId: String,
        meta: OfflineDownloadMeta,
        state: OfflineDownloadState = OfflineDownloadState.DOWNLOADING,
        percentDownloaded: Float = 0f,
        bytesDownloaded: Long = 0L,
        contentLength: Long = 100_000L
    ): OfflineDownloadItem {
        return OfflineDownloadItem(
            contentId = contentId,
            meta = meta,
            state = state,
            percentDownloaded = percentDownloaded,
            bytesDownloaded = bytesDownloaded,
            contentLength = contentLength
        )
    }

    // ==================== 1. OfflineCacheManager.buildContentId ====================

    @Test
    fun buildContentId_sameVodIdAndUrl_returnsStableConsistentId() {
        val url = "https://cdn.example.com/videos/ep01/index.m3u8"
        val id1 = OfflineCacheManager.buildContentId("12345", url)
        val id2 = OfflineCacheManager.buildContentId("12345", url)

        assertEquals(id1, id2)
        assertTrue("contentId 应以 vodId_ 开头", id1.startsWith("12345_"))
        val hashPart = id1.substringAfter("12345_")
        assertTrue("哈希后缀应为无符号小写十六进制", hashPart.matches(Regex("^[0-9a-f]+$")))
    }

    @Test
    fun buildContentId_trimsLeadingAndTrailingWhitespace() {
        val clean = OfflineCacheManager.buildContentId(
            "vod888",
            "https://cdn.example.com/stream/master.m3u8"
        )
        val padded = OfflineCacheManager.buildContentId(
            "  \tvod888 \n",
            " \n https://cdn.example.com/stream/master.m3u8\t "
        )

        assertEquals(clean, padded)
    }

    @Test
    fun buildContentId_differentUrlsOrVodIds_produceDifferentIds() {
        val urlA = "https://cdn.example.com/stream/ep01.m3u8"
        val urlB = "https://cdn.example.com/stream/ep02.m3u8"

        val idVod1UrlA = OfflineCacheManager.buildContentId("vod_1", urlA)
        val idVod1UrlB = OfflineCacheManager.buildContentId("vod_1", urlB)
        val idVod2UrlA = OfflineCacheManager.buildContentId("vod_2", urlA)

        assertNotEquals("同一影片不同剧集 URL 应生成不同 contentId", idVod1UrlA, idVod1UrlB)
        assertNotEquals("不同影片即使 URL 相同也应生成不同 contentId", idVod1UrlA, idVod2UrlA)
    }

    @Test
    fun buildContentId_blankVodId_fallsBackSafelyWithoutCrash() {
        val url1 = "https://cdn.example.com/fallback/1.mp4"
        val url2 = "https://cdn.example.com/fallback/2.mp4"

        val emptyVodId = OfflineCacheManager.buildContentId("", url1)
        val blankVodId = OfflineCacheManager.buildContentId("   \t ", url1)
        val emptyVodOtherUrl = OfflineCacheManager.buildContentId("", url2)

        assertTrue("空 vodId 应回退到 vod_ 前缀", emptyVodId.startsWith("vod_"))
        assertEquals("空字符串与纯空白 vodId 应生成一致结果", emptyVodId, blankVodId)
        assertNotEquals("空 vodId 兜底下不同 URL 仍应区分", emptyVodId, emptyVodOtherUrl)
    }

    // ==================== 2. OfflineCacheManager.findItemForEpisode ====================

    @Test
    fun findItemForEpisode_prefersExactContentIdMatchOverUrlFallback() {
        val sharedUrl = "https://cdn.example.com/movie/play.m3u8"
        val exactId = OfflineCacheManager.buildContentId("vod_target", sharedUrl)
        val otherId = OfflineCacheManager.buildContentId("vod_other", sharedUrl)

        val fallbackItem = sampleItem(
            contentId = otherId,
            meta = sampleMeta(vodId = "vod_other", episodeTitle = "其他来源", streamUrl = sharedUrl),
            state = OfflineDownloadState.QUEUED
        )
        val exactItem = sampleItem(
            contentId = exactId,
            meta = sampleMeta(vodId = "vod_target", episodeTitle = "精准命中", streamUrl = sharedUrl),
            state = OfflineDownloadState.COMPLETED,
            percentDownloaded = 100f
        )

        // 故意把 fallbackItem 放在前面，验证优先按 contentId 命中
        val map = linkedMapOf(
            otherId to fallbackItem,
            exactId to exactItem
        )

        val found = OfflineCacheManager.findItemForEpisode(map, "vod_target", sharedUrl)
        assertNotNull(found)
        assertEquals(exactId, found?.contentId)
        assertEquals("精准命中", found?.meta?.episodeTitle)
    }

    @Test
    fun findItemForEpisode_fallsBackToStreamUrlMatchWhenContentIdDiffers() {
        val streamUrl = "https://cdn.example.com/drama/ep05.m3u8"
        val legacyKey = OfflineCacheManager.buildContentId("old_vod_id", streamUrl)
        val cachedItem = sampleItem(
            contentId = legacyKey,
            meta = sampleMeta(vodId = "old_vod_id", episodeTitle = "第05集", streamUrl = "  $streamUrl  "),
            state = OfflineDownloadState.COMPLETED,
            percentDownloaded = 100f
        )

        val map = mapOf(legacyKey to cachedItem)
        val found = OfflineCacheManager.findItemForEpisode(map, "new_vod_id", " $streamUrl ")

        assertNotNull("contentId 未命中时应通过 streamUrl 兜底命中", found)
        assertEquals(legacyKey, found?.contentId)
    }

    @Test
    fun findItemForEpisode_blankUrlOrMissingEntry_returnsNull() {
        val url = "https://cdn.example.com/drama/ep01.m3u8"
        val key = OfflineCacheManager.buildContentId("vod1", url)
        val map = mapOf(
            key to sampleItem(contentId = key, meta = sampleMeta(vodId = "vod1", streamUrl = url))
        )

        assertNull(OfflineCacheManager.findItemForEpisode(map, "vod1", ""))
        assertNull(OfflineCacheManager.findItemForEpisode(map, "vod1", "   \t\n  "))
        assertNull(OfflineCacheManager.findItemForEpisode(emptyMap(), "vod1", url))
        assertNull(
            OfflineCacheManager.findItemForEpisode(
                map,
                "vod1",
                "https://cdn.example.com/drama/ep99.m3u8"
            )
        )
    }

    // ==================== 3. OfflineDownloadMeta JSON 序列化/反序列化 ====================

    @Test
    fun offlineDownloadMeta_roundTripSerialization_preservesChineseAndAllFields() {
        val original = OfflineDownloadMeta(
            vodId = "vod_cn_2025",
            vodName = "流浪地球2（4K杜比视界）",
            vodPic = "https://img.example.com/cover/wandering_earth_2.webp?w=600",
            episodeTitle = "第01集·太空电梯危机",
            streamUrl = "https://cdn.example.com/hls/2025/ep01.m3u8?token=abc_123&hd=1",
            sourceId = "cms_source_01",
            sourceName = "极速蓝光资源",
            episodeIndex = 12,
            routeName = "量子M3U8"
        )

        val encoded = compatJson.encodeToString(original)
        val utf8Bytes = encoded.toByteArray(Charsets.UTF_8)
        val decoded = compatJson.decodeFromString<OfflineDownloadMeta>(String(utf8Bytes, Charsets.UTF_8))

        assertEquals(original, decoded)
    }

    @Test
    fun offlineDownloadMeta_minimalJsonMissingOptionalFields_usesDefaults() {
        val minimalJson = """
            {
              "vodId": "v900",
              "vodName": "繁花",
              "episodeTitle": "第08集",
              "streamUrl": "https://cdn.example.com/fanhua/08.m3u8"
            }
        """.trimIndent()

        val decoded = compatJson.decodeFromString<OfflineDownloadMeta>(minimalJson)

        assertEquals("v900", decoded.vodId)
        assertEquals("繁花", decoded.vodName)
        assertEquals("第08集", decoded.episodeTitle)
        assertEquals("https://cdn.example.com/fanhua/08.m3u8", decoded.streamUrl)
        assertEquals("", decoded.vodPic)
        assertEquals("", decoded.sourceId)
        assertEquals("离线缓存", decoded.sourceName)
        assertEquals(0, decoded.episodeIndex)
        assertEquals("离线缓存", decoded.routeName)
    }

    @Test
    fun offlineDownloadMeta_withUnknownExtraFields_deserializesSafely() {
        val futureJson = """
            {
              "vodId": "v901",
              "vodName": "庆余年",
              "episodeTitle": "第02集",
              "streamUrl": "https://cdn.example.com/qyn/02.mp4",
              "futureFlag": true,
              "codec": "hevc"
            }
        """.trimIndent()

        val decoded = compatJson.decodeFromString<OfflineDownloadMeta>(futureJson)
        assertEquals("v901", decoded.vodId)
        assertEquals("庆余年", decoded.vodName)
        assertEquals("第02集", decoded.episodeTitle)
    }

    // ==================== 4. OfflineDownloadItem 状态与进度边界 ====================

    @Test
    fun offlineDownloadItem_stateFlags_matchEachDownloadState() {
        val meta = sampleMeta()

        val queued = sampleItem("id_q", meta, state = OfflineDownloadState.QUEUED)
        assertTrue(queued.isActive)
        assertFalse(queued.isCompleted)
        assertFalse(queued.isFailed)

        val downloading = sampleItem("id_d", meta, state = OfflineDownloadState.DOWNLOADING)
        assertTrue(downloading.isActive)
        assertFalse(downloading.isCompleted)
        assertFalse(downloading.isFailed)

        val completed = sampleItem("id_c", meta, state = OfflineDownloadState.COMPLETED, percentDownloaded = 100f)
        assertTrue(completed.isCompleted)
        assertFalse(completed.isActive)
        assertFalse(completed.isFailed)

        val failed = sampleItem("id_f", meta, state = OfflineDownloadState.FAILED)
        assertTrue(failed.isFailed)
        assertFalse(failed.isCompleted)
        assertFalse(failed.isActive)

        val stopped = sampleItem("id_s", meta, state = OfflineDownloadState.STOPPED)
        assertFalse(stopped.isCompleted)
        assertFalse(stopped.isActive)
        assertFalse(stopped.isFailed)

        val removing = sampleItem("id_r", meta, state = OfflineDownloadState.REMOVING)
        assertFalse(removing.isCompleted)
        assertFalse(removing.isActive)
        assertFalse(removing.isFailed)
    }

    @Test
    fun offlineDownloadItem_displayPercent_handlesBoundariesAndNonCompletedClamp() {
        val meta = sampleMeta()

        // 负百分比（如 Media3 C.PERCENTAGE_UNSET = -1f）与 NaN 应安全归 0
        assertEquals(0, sampleItem("1", meta, OfflineDownloadState.DOWNLOADING, -1f).displayPercent)
        assertEquals(0, sampleItem("2", meta, OfflineDownloadState.QUEUED, -50.5f).displayPercent)
        assertEquals(0, sampleItem("3", meta, OfflineDownloadState.DOWNLOADING, Float.NaN).displayPercent)

        // 0%、普通进度与 99.8%
        assertEquals(0, sampleItem("4", meta, OfflineDownloadState.DOWNLOADING, 0f).displayPercent)
        assertEquals(42, sampleItem("5", meta, OfflineDownloadState.DOWNLOADING, 42.9f).displayPercent)
        assertEquals(99, sampleItem("6", meta, OfflineDownloadState.DOWNLOADING, 99.8f).displayPercent)

        // 未完成状态即使浮点进度达到或超过 100%，也应钳制为 99%
        assertEquals(99, sampleItem("7", meta, OfflineDownloadState.DOWNLOADING, 100f).displayPercent)
        assertEquals(99, sampleItem("8", meta, OfflineDownloadState.STOPPED, 120f).displayPercent)
        assertEquals(99, sampleItem("9", meta, OfflineDownloadState.FAILED, 100f).displayPercent)

        // COMPLETED 状态无论原始百分比为何值，均固定返回 100%
        assertEquals(100, sampleItem("10", meta, OfflineDownloadState.COMPLETED, 100f).displayPercent)
        assertEquals(100, sampleItem("11", meta, OfflineDownloadState.COMPLETED, 99.8f).displayPercent)
        assertEquals(100, sampleItem("12", meta, OfflineDownloadState.COMPLETED, 0f).displayPercent)
        assertEquals(100, sampleItem("13", meta, OfflineDownloadState.COMPLETED, -1f).displayPercent)
    }

    // ==================== 5. formatByteSize ====================

    @Test
    fun formatByteSize_zeroAndNegative_returnsEmptyString() {
        assertEquals("", formatByteSize(0L))
        assertEquals("", formatByteSize(-1L))
        assertEquals("", formatByteSize(-1024L * 1024L))
        assertEquals("", formatByteSize(Long.MIN_VALUE))
    }

    @Test
    fun formatByteSize_bytesKilobytesMegabytesGigabytes_formatsAccurately() {
        // B 级别
        assertEquals("1 B", formatByteSize(1L))
        assertEquals("512 B", formatByteSize(512L))
        assertEquals("1023 B", formatByteSize(1023L))

        // KB 级别
        assertEquals("1 KB", formatByteSize(1024L))
        assertEquals("2 KB", formatByteSize(2048L))
        assertEquals("500 KB", formatByteSize(500L * 1024L))

        // MB 级别
        val oneMb = 1024L * 1024L
        assertEquals("1.0 MB", formatByteSize(oneMb))
        assertEquals("1.5 MB", formatByteSize(oneMb + 512L * 1024L))
        assertEquals("256.0 MB", formatByteSize(256L * oneMb))

        // GB 级别
        val oneGb = 1024L * 1024L * 1024L
        assertEquals("1.00 GB", formatByteSize(oneGb))
        assertEquals("1.50 GB", formatByteSize(oneGb + 512L * oneMb))
        assertEquals("2.25 GB", formatByteSize(2L * oneGb + 256L * oneMb))
    }

    // ==================== 6. PlayerSettings 向后兼容反序列化 ====================

    @Test
    fun playerSettings_legacyJsonWithoutSkipOutroSec_defaultsSkipOutroToZero() {
        val legacyJson = """
            {
              "adFilterEnabled": false,
              "autoPlayNext": true,
              "defaultSpeed": 1.25,
              "skipIntroSec": 105
            }
        """.trimIndent()

        val decoded = compatJson.decodeFromString<PlayerSettings>(legacyJson)

        assertFalse(decoded.adFilterEnabled)
        assertTrue(decoded.autoPlayNext)
        assertEquals(1.25f, decoded.defaultSpeed, 1e-4f)
        assertEquals(105, decoded.skipIntroSec)
        assertEquals(0, decoded.skipOutroSec)
    }

    @Test
    fun playerSettings_emptyJson_populatesAllDefaultValues() {
        val decoded = compatJson.decodeFromString<PlayerSettings>("{}")

        assertEquals(PlayerSettings(), decoded)
        assertTrue(decoded.adFilterEnabled)
        assertTrue(decoded.autoPlayNext)
        assertEquals(1.0f, decoded.defaultSpeed, 1e-4f)
        assertEquals(90, decoded.skipIntroSec)
        assertEquals(0, decoded.skipOutroSec)
    }

    @Test
    fun playerSettings_fullJsonRoundTrip_preservesIntroAndOutroSeconds() {
        val original = PlayerSettings(
            adFilterEnabled = true,
            autoPlayNext = false,
            defaultSpeed = 1.5f,
            skipIntroSec = 120,
            skipOutroSec = 150
        )

        val encoded = compatJson.encodeToString(original)
        val decoded = compatJson.decodeFromString<PlayerSettings>(encoded)

        assertEquals(original, decoded)
        assertEquals(120, decoded.skipIntroSec)
        assertEquals(150, decoded.skipOutroSec)
        assertEquals(0, PlayerSettings.MIN_SKIP_SEC)
        assertEquals(180, PlayerSettings.MAX_SKIP_SEC)
    }

    @Test
    fun playerSettings_jsonWithUnknownFields_deserializesSafely() {
        val jsonWithExtras = """
            {
              "adFilterEnabled": true,
              "autoPlayNext": true,
              "defaultSpeed": 2.0,
              "skipIntroSec": 60,
              "skipOutroSec": 90,
              "deprecatedToggle": "legacy_value"
            }
        """.trimIndent()

        val decoded = compatJson.decodeFromString<PlayerSettings>(jsonWithExtras)
        assertEquals(60, decoded.skipIntroSec)
        assertEquals(90, decoded.skipOutroSec)
        assertEquals(2.0f, decoded.defaultSpeed, 1e-4f)
    }
}
