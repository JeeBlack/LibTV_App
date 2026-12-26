package com.libreplay.app

import com.libreplay.app.data.mock.DemoMockSource
import com.libreplay.app.data.model.VodItem
import com.libreplay.app.data.network.CmsRepository
import com.libreplay.app.data.parser.CmsParser
import com.libreplay.app.util.DragAxis
import com.libreplay.app.util.PlayerControlHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

/**
 * 改造二：播放页手势控制（左亮/右音/左右进度）与自定义跳过片头/片尾（0-180s）单元测试。
 */
class PlayerControlHelperTest {

    // ==================== 1. 常量与跳过秒数校验 (validateSkipSeconds) ====================

    @Test
    fun skipConstants_matchExpectedRange() {
        assertEquals(0, PlayerControlHelper.MIN_SKIP_SEC)
        assertEquals(180, PlayerControlHelper.MAX_SKIP_SEC)
    }

    @Test
    fun validateSkipSeconds_validInputs_returnParsedValueAndNullError() {
        val validCases = listOf(
            "0" to 0,
            "180" to 180,
            "90" to 90,
            " 45 " to 45,
            "\t120\n" to 120
        )

        for ((raw, expected) in validCases) {
            val (parsed, error) = PlayerControlHelper.validateSkipSeconds(raw)
            assertEquals("输入 \"$raw\" 应解析为 $expected", expected, parsed)
            assertNull("合法输入 \"$raw\" 不应返回错误文案", error)
        }
    }

    @Test
    fun validateSkipSeconds_invalidInputs_returnNullValueAndNonBlankError() {
        val invalidCases = listOf(
            "",
            " ",
            "   \t ",
            "-1",
            "-90",
            "181",
            "999",
            "abc",
            "12.5",
            "90s",
            "99999999999999"
        )

        for (raw in invalidCases) {
            val (parsed, error) = PlayerControlHelper.validateSkipSeconds(raw)
            assertNull("非法输入 \"$raw\" 应返回 null 值", parsed)
            assertNotNull("非法输入 \"$raw\" 应返回错误文案", error)
            assertTrue("非法输入 \"$raw\" 的错误文案不应为空白", error!!.isNotBlank())
        }
    }

    // ==================== 2. 跳过秒数钳制 (clampSkipSeconds) ====================

    @Test
    fun clampSkipSeconds_clampsBelowZeroAbove180AndPreservesInRange() {
        assertEquals(0, PlayerControlHelper.clampSkipSeconds(-1))
        assertEquals(0, PlayerControlHelper.clampSkipSeconds(-100))
        assertEquals(0, PlayerControlHelper.clampSkipSeconds(Int.MIN_VALUE))

        assertEquals(0, PlayerControlHelper.clampSkipSeconds(0))
        assertEquals(1, PlayerControlHelper.clampSkipSeconds(1))
        assertEquals(90, PlayerControlHelper.clampSkipSeconds(90))
        assertEquals(179, PlayerControlHelper.clampSkipSeconds(179))
        assertEquals(180, PlayerControlHelper.clampSkipSeconds(180))

        assertEquals(180, PlayerControlHelper.clampSkipSeconds(181))
        assertEquals(180, PlayerControlHelper.clampSkipSeconds(999))
        assertEquals(180, PlayerControlHelper.clampSkipSeconds(Int.MAX_VALUE))
    }

    // ==================== 3. 手势方向判定 (resolveGestureAxis) ====================

    @Test
    fun resolveGestureAxis_horizontalDrag_returnsHorizontalSeekRegardlessOfStartSide() {
        val width = 1000f

        assertEquals(
            DragAxis.HORIZONTAL_SEEK,
            PlayerControlHelper.resolveGestureAxis(150f, width, 80f, 12f)
        )
        assertEquals(
            DragAxis.HORIZONTAL_SEEK,
            PlayerControlHelper.resolveGestureAxis(850f, width, -120f, 20f)
        )
        assertEquals(
            DragAxis.HORIZONTAL_SEEK,
            PlayerControlHelper.resolveGestureAxis(200f, width, -60f, -15f)
        )
        assertEquals(
            DragAxis.HORIZONTAL_SEEK,
            PlayerControlHelper.resolveGestureAxis(800f, width, 60f, -15f)
        )
    }

    @Test
    fun resolveGestureAxis_verticalDragOnLeftHalf_returnsLeftBrightness() {
        val width = 1000f

        assertEquals(
            DragAxis.LEFT_BRIGHTNESS,
            PlayerControlHelper.resolveGestureAxis(0f, width, 5f, -80f)
        )
        assertEquals(
            DragAxis.LEFT_BRIGHTNESS,
            PlayerControlHelper.resolveGestureAxis(250f, width, -10f, 90f)
        )
        assertEquals(
            DragAxis.LEFT_BRIGHTNESS,
            PlayerControlHelper.resolveGestureAxis(499f, width, 0f, -40f)
        )
    }

    @Test
    fun resolveGestureAxis_verticalDragOnRightHalf_returnsRightVolume() {
        val width = 1000f

        assertEquals(
            DragAxis.RIGHT_VOLUME,
            PlayerControlHelper.resolveGestureAxis(501f, width, 0f, -40f)
        )
        assertEquals(
            DragAxis.RIGHT_VOLUME,
            PlayerControlHelper.resolveGestureAxis(750f, width, 12f, 90f)
        )
        assertEquals(
            DragAxis.RIGHT_VOLUME,
            PlayerControlHelper.resolveGestureAxis(1000f, width, -5f, -80f)
        )
    }

    // ==================== 4. 亮度手势计算 (computeBrightness) ====================

    @Test
    fun computeBrightness_dragUpIncreasesAndDragDownDecreasesMonotonically() {
        val height = 1000f
        val start = 0.5f

        val unchanged = PlayerControlHelper.computeBrightness(start, 0f, height)
        assertEquals(start, unchanged, 1e-4f)

        val slightUp = PlayerControlHelper.computeBrightness(start, -100f, height)
        val largerUp = PlayerControlHelper.computeBrightness(start, -250f, height)
        assertTrue("向上滑（负 dy）应调高亮度", slightUp > start)
        assertTrue("向上滑距离越大，亮度应越高", largerUp > slightUp)
        assertTrue(largerUp <= 1.0f)

        val slightDown = PlayerControlHelper.computeBrightness(start, 100f, height)
        val largerDown = PlayerControlHelper.computeBrightness(start, 250f, height)
        assertTrue("向下滑（正 dy）应降低亮度", slightDown < start)
        assertTrue("向下滑距离越大，亮度应越低", largerDown < slightDown)
        assertTrue(largerDown >= 0.01f)
    }

    @Test
    fun computeBrightness_clampsToUpper1fAndLower001fBounds() {
        val height = 1000f

        assertEquals(1.0f, PlayerControlHelper.computeBrightness(0.5f, -2000f, height), 1e-4f)
        assertEquals(1.0f, PlayerControlHelper.computeBrightness(1.0f, -50f, height), 1e-4f)

        assertEquals(0.01f, PlayerControlHelper.computeBrightness(0.5f, 2000f, height), 1e-4f)
        assertEquals(0.01f, PlayerControlHelper.computeBrightness(0.01f, 50f, height), 1e-4f)
        assertEquals(0.01f, PlayerControlHelper.computeBrightness(0.0f, 0f, height), 1e-4f)
    }

    @Test
    fun computeBrightness_nonPositiveContainerHeight_staysSafeAndInRange() {
        val resZero = PlayerControlHelper.computeBrightness(0.5f, -100f, 0f)
        val resNeg = PlayerControlHelper.computeBrightness(0.5f, 100f, -200f)

        assertFalse(resZero.isNaN())
        assertFalse(resNeg.isNaN())
        assertTrue(resZero in 0.01f..1.0f)
        assertTrue(resNeg in 0.01f..1.0f)
    }

    // ==================== 5. 音量手势计算 (computeVolume) ====================

    @Test
    fun computeVolume_dragUpIncreasesAndDragDownDecreases_maxVolume15() {
        val height = 1000f
        val maxVol = 15
        val startRatio = 0.5f

        val (sameRatio, sameVol) = PlayerControlHelper.computeVolume(startRatio, 0f, height, maxVol)
        assertEquals(0.5f, sameRatio, 1e-4f)
        assertEquals((0.5f * maxVol).roundToInt(), sameVol)

        val (upRatio, upVol) = PlayerControlHelper.computeVolume(startRatio, -200f, height, maxVol)
        assertTrue("向上滑（负 dy）应增大音量比例", upRatio > startRatio)
        assertTrue("向上滑应增大目标音量格数", upVol > sameVol)
        assertEquals((upRatio * maxVol).roundToInt().coerceIn(0, maxVol), upVol)

        val (downRatio, downVol) = PlayerControlHelper.computeVolume(startRatio, 200f, height, maxVol)
        assertTrue("向下滑（正 dy）应减小音量比例", downRatio < startRatio)
        assertTrue("向下滑应减小目标音量格数", downVol < sameVol)
        assertEquals((downRatio * maxVol).roundToInt().coerceIn(0, maxVol), downVol)
    }

    @Test
    fun computeVolume_clampsExactBoundsForMaxVolume15And25() {
        val height = 1000f

        // maxVolume = 15 上下界
        val (maxRatio15, maxVol15) = PlayerControlHelper.computeVolume(0.5f, -2500f, height, 15)
        assertEquals(1.0f, maxRatio15, 1e-4f)
        assertEquals(15, maxVol15)

        val (minRatio15, minVol15) = PlayerControlHelper.computeVolume(0.5f, 2500f, height, 15)
        assertEquals(0.0f, minRatio15, 1e-4f)
        assertEquals(0, minVol15)

        // maxVolume = 25（常见国产平板/旗舰机型细分音量阶梯）上下界与中间值
        val (midRatio25, midVol25) = PlayerControlHelper.computeVolume(0.4f, 0f, height, 25)
        assertEquals(0.4f, midRatio25, 1e-4f)
        assertEquals(10, midVol25)

        val (upRatio25, upVol25) = PlayerControlHelper.computeVolume(0.4f, -150f, height, 25)
        assertTrue(upRatio25 > 0.4f)
        assertTrue(upVol25 > 10 && upVol25 <= 25)
        assertEquals((upRatio25 * 25).roundToInt().coerceIn(0, 25), upVol25)

        val (maxRatio25, maxVol25) = PlayerControlHelper.computeVolume(0.8f, -2000f, height, 25)
        assertEquals(1.0f, maxRatio25, 1e-4f)
        assertEquals(25, maxVol25)

        val (minRatio25, minVol25) = PlayerControlHelper.computeVolume(0.2f, 2000f, height, 25)
        assertEquals(0.0f, minRatio25, 1e-4f)
        assertEquals(0, minVol25)
    }

    // ==================== 6. 进度手势计算 (computeSeekTarget) ====================

    @Test
    fun computeSeekTarget_longVideo_scalesWithinMax180sRange() {
        val durationMs = 3_600_000L // 60 分钟长片
        val startMs = 600_000L      // 10 分钟处
        val width = 1000f

        // 右滑半屏：180s * 0.5 = +90s
        val (forwardHalfTarget, forwardHalfDelta) =
            PlayerControlHelper.computeSeekTarget(startMs, durationMs, 500f, width)
        assertEquals(690_000L, forwardHalfTarget)
        assertEquals(90_000L, forwardHalfDelta)

        // 右滑整屏：最多缩放 180s（而非 3600s）
        val (forwardFullTarget, forwardFullDelta) =
            PlayerControlHelper.computeSeekTarget(startMs, durationMs, 1000f, width)
        assertEquals(780_000L, forwardFullTarget)
        assertEquals(180_000L, forwardFullDelta)

        // 左滑半屏：-90s
        val (rewindHalfTarget, rewindHalfDelta) =
            PlayerControlHelper.computeSeekTarget(startMs, durationMs, -500f, width)
        assertEquals(510_000L, rewindHalfTarget)
        assertEquals(-90_000L, rewindHalfDelta)
    }

    @Test
    fun computeSeekTarget_shortVideo_scalesByActualDuration() {
        val durationMs = 60_000L // 60 秒短片（< 180s）
        val startMs = 20_000L
        val width = 1000f

        // 右滑半屏：60s * 0.5 = +30s
        val (forwardTarget, forwardDelta) =
            PlayerControlHelper.computeSeekTarget(startMs, durationMs, 500f, width)
        assertEquals(50_000L, forwardTarget)
        assertEquals(30_000L, forwardDelta)

        // 左滑 1/4 屏：60s * -0.25 = -15s
        val (rewindTarget, rewindDelta) =
            PlayerControlHelper.computeSeekTarget(startMs, durationMs, -250f, width)
        assertEquals(5_000L, rewindTarget)
        assertEquals(-15_000L, rewindDelta)
    }

    @Test
    fun computeSeekTarget_clampsBetweenZeroAndDuration() {
        val durationMs = 120_000L
        val width = 1000f

        // 接近片尾继续右滑，不得超过 durationMs
        val (endTarget, endDelta) =
            PlayerControlHelper.computeSeekTarget(110_000L, durationMs, 800f, width)
        assertEquals(durationMs, endTarget)
        assertEquals(10_000L, endDelta)

        // 接近片头继续左滑，不得低于 0L
        val (startTarget, startDelta) =
            PlayerControlHelper.computeSeekTarget(8_000L, durationMs, -800f, width)
        assertEquals(0L, startTarget)
        assertEquals(-8_000L, startDelta)
    }

    @Test
    fun computeSeekTarget_nonPositiveDuration_returnsSafeValues() {
        val (zeroDurTarget, zeroDurDelta) =
            PlayerControlHelper.computeSeekTarget(0L, 0L, 400f, 1000f)
        assertEquals(0L, zeroDurTarget)
        assertEquals(0L, zeroDurDelta)

        val (negDurTarget, negDurDelta) =
            PlayerControlHelper.computeSeekTarget(10_000L, -1L, -300f, 1000f)
        assertTrue("durationMs <= 0 时目标位置不应为负", negDurTarget >= 0L)
        assertEquals("durationMs <= 0 时偏移量应为 0", 0L, negDurDelta)
    }

    // ==================== 7. 自动跳过片头判定 (computeAutoSkipIntroTargetMs) ====================

    @Test
    fun computeAutoSkipIntroTargetMs_normalStartFromBeginning_returnsIntroMs() {
        val durationMs = 2_700_000L // 45 分钟

        // 从 0ms 起播
        assertEquals(
            90_000L,
            PlayerControlHelper.computeAutoSkipIntroTargetMs(90, durationMs, 0L, true, false)
        )
        // 起播后 2s 仍在片头区间内
        assertEquals(
            90_000L,
            PlayerControlHelper.computeAutoSkipIntroTargetMs(90, durationMs, 2_000L, true, false)
        )
        // 最大合法片头时长 180s
        assertEquals(
            180_000L,
            PlayerControlHelper.computeAutoSkipIntroTargetMs(180, durationMs, 0L, true, false)
        )
        // 刚好超过最小总时长阈值 (intro + 10s + 1ms)
        assertEquals(
            90_000L,
            PlayerControlHelper.computeAutoSkipIntroTargetMs(90, 100_001L, 0L, true, false)
        )
    }

    @Test
    fun computeAutoSkipIntroTargetMs_disabledResumeAlreadySkippedShortOrPastIntro_returnsNull() {
        val durationMs = 2_700_000L

        // skipIntroSec = 0 或负数
        assertNull(PlayerControlHelper.computeAutoSkipIntroTargetMs(0, durationMs, 0L, true, false))
        assertNull(PlayerControlHelper.computeAutoSkipIntroTargetMs(-10, durationMs, 0L, true, false))

        // 断点续播 (startedFromBeginning = false)
        assertNull(PlayerControlHelper.computeAutoSkipIntroTargetMs(90, durationMs, 10_000L, false, false))

        // 本集已经跳过一次 (alreadySkipped = true)
        assertNull(PlayerControlHelper.computeAutoSkipIntroTargetMs(90, durationMs, 0L, true, true))

        // 短视频 (durationMs <= intro + 10s)
        assertNull(PlayerControlHelper.computeAutoSkipIntroTargetMs(90, 100_000L, 0L, true, false))
        assertNull(PlayerControlHelper.computeAutoSkipIntroTargetMs(90, 60_000L, 0L, true, false))
        assertNull(PlayerControlHelper.computeAutoSkipIntroTargetMs(90, 0L, 0L, true, false))

        // 当前位置已到达或超过片头终点
        assertNull(PlayerControlHelper.computeAutoSkipIntroTargetMs(90, durationMs, 90_000L, true, false))
        assertNull(PlayerControlHelper.computeAutoSkipIntroTargetMs(90, durationMs, 150_000L, true, false))
    }

    // ==================== 8. 自动跳过片尾判定 (shouldAutoSkipOutro) ====================

    @Test
    fun shouldAutoSkipOutro_enteringOutroWhilePlaying_returnsTrue() {
        val durationMs = 2_700_000L // 45 分钟
        val outroStartMs = durationMs - 120_000L // 2_580_000L

        // 恰好到达片尾起点
        assertTrue(
            PlayerControlHelper.shouldAutoSkipOutro(120, 90, durationMs, outroStartMs, true, false)
        )
        // 已深入片尾区间
        assertTrue(
            PlayerControlHelper.shouldAutoSkipOutro(120, 90, durationMs, outroStartMs + 30_000L, true, false)
        )
        // skipIntroSec = 0 且刚好超过最短允许总时长 (outro + 15s + 1ms)
        assertTrue(
            PlayerControlHelper.shouldAutoSkipOutro(120, 0, 135_001L, 15_001L, true, false)
        )
    }

    @Test
    fun shouldAutoSkipOutro_beforeOutroDisabledPausedAlreadySkippedOrShort_returnsFalse() {
        val durationMs = 2_700_000L
        val outroStartMs = durationMs - 120_000L

        // 未到达片尾区间
        assertFalse(
            PlayerControlHelper.shouldAutoSkipOutro(120, 90, durationMs, outroStartMs - 1L, true, false)
        )
        assertFalse(
            PlayerControlHelper.shouldAutoSkipOutro(120, 90, durationMs, 1_200_000L, true, false)
        )

        // skipOutroSec = 0 或负数
        assertFalse(
            PlayerControlHelper.shouldAutoSkipOutro(0, 90, durationMs, durationMs - 1_000L, true, false)
        )
        assertFalse(
            PlayerControlHelper.shouldAutoSkipOutro(-15, 90, durationMs, durationMs - 1_000L, true, false)
        )

        // 暂停状态 (isPlaying = false)
        assertFalse(
            PlayerControlHelper.shouldAutoSkipOutro(120, 90, durationMs, outroStartMs + 5_000L, false, false)
        )

        // 已跳过 (alreadySkipped = true)
        assertFalse(
            PlayerControlHelper.shouldAutoSkipOutro(120, 90, durationMs, outroStartMs + 5_000L, true, true)
        )

        // 短视频 (durationMs <= outro + 15s)
        assertFalse(
            PlayerControlHelper.shouldAutoSkipOutro(120, 0, 135_000L, 20_000L, true, false)
        )
        assertFalse(
            PlayerControlHelper.shouldAutoSkipOutro(120, 0, 90_000L, 50_000L, true, false)
        )
        assertFalse(
            PlayerControlHelper.shouldAutoSkipOutro(120, 0, 0L, 0L, true, false)
        )
    }

    @Test
    fun shouldAutoSkipOutro_positionStillInsideIntroGuard_returnsFalse() {
        // 视频总长 200s，片头 90s，片尾 120s -> 片尾起点 80s 落在片头保护区间 (<= 90s) 内
        val durationMs = 200_000L
        val skipIntroSec = 90
        val skipOutroSec = 120

        // 85s >= outroStart(80s)，但仍在片头保护区间内 (<= 90s)，不应误触发跳片尾
        assertFalse(
            PlayerControlHelper.shouldAutoSkipOutro(skipOutroSec, skipIntroSec, durationMs, 85_000L, true, false)
        )
        // 恰好位于片头边界 90s，仍不触发
        assertFalse(
            PlayerControlHelper.shouldAutoSkipOutro(skipOutroSec, skipIntroSec, durationMs, 90_000L, true, false)
        )
        // 越过片头保护边界 90s+1ms 且位于片尾区间内，正常触发
        assertTrue(
            PlayerControlHelper.shouldAutoSkipOutro(skipOutroSec, skipIntroSec, durationMs, 90_001L, true, false)
        )
    }

    // ==================== 隐藏入口连击解锁 & 默认内置 15 资源测试 ====================

    @Test
    fun registerHiddenEntryTap_fiveRapidTaps_silentFirstTwoHintsThirdFourthUnlocksFifth() {
        val r1 = PlayerControlHelper.registerHiddenEntryTap(0, 0L, 1_000L)
        assertEquals(1, r1.nextCount)
        assertFalse(r1.unlocked)
        assertNull(r1.remainingForHint)

        val r2 = PlayerControlHelper.registerHiddenEntryTap(r1.nextCount, 1_000L, 1_400L)
        assertEquals(2, r2.nextCount)
        assertFalse(r2.unlocked)
        assertNull(r2.remainingForHint)

        val r3 = PlayerControlHelper.registerHiddenEntryTap(r2.nextCount, 1_400L, 1_800L)
        assertEquals(3, r3.nextCount)
        assertFalse(r3.unlocked)
        assertEquals(2, r3.remainingForHint)

        val r4 = PlayerControlHelper.registerHiddenEntryTap(r3.nextCount, 1_800L, 2_200L)
        assertEquals(4, r4.nextCount)
        assertFalse(r4.unlocked)
        assertEquals(1, r4.remainingForHint)

        val r5 = PlayerControlHelper.registerHiddenEntryTap(r4.nextCount, 2_200L, 2_600L)
        assertEquals(0, r5.nextCount)
        assertTrue(r5.unlocked)
        assertNull(r5.remainingForHint)
    }

    @Test
    fun registerHiddenEntryTap_exceedingInterval_resetsCountSilently() {
        val r1 = PlayerControlHelper.registerHiddenEntryTap(3, 1_000L, 2_600L)
        assertEquals(1, r1.nextCount)
        assertFalse(r1.unlocked)
        assertNull(r1.remainingForHint)
    }

    @Test
    fun defaultPresetSources_containsAll15UniqueEnabledRealSources() {
        val defaults = DemoMockSource.defaultSources
        assertEquals(15, defaults.size)
        assertTrue(defaults.all { it.enabled && !it.isMock })
        val uniqueUrls = defaults.map { it.apiUrl.trim().trimEnd('/').lowercase() }.toSet()
        assertEquals(15, uniqueUrls.size)
        assertTrue(uniqueUrls.contains("https://www.hongniuzy2.com/api.php/provide/vod"))
        assertTrue(uniqueUrls.contains("https://jyzyapi.com/provide/vod"))
        assertTrue(uniqueUrls.contains("https://caiji.maotaizy.cc/api.php/provide/vod"))
        assertTrue(uniqueUrls.contains("https://api.wujinapi.me/api.php/provide/vod/from/wjm3u8"))
        assertTrue(uniqueUrls.contains("https://jszyapi.com/api.php/provide/vod/at/json"))
        assertTrue(uniqueUrls.contains("https://ikunzyapi.com/api.php/provide/vod"))
    }

    @Test
    fun parseBatchSourcesJson_acceptsBothUrlAndApiFieldsWithExtraMetadata() {
        val json = """
            [
              {"name":"无尽","url":"https://api.wujinapi.me/api.php/provide/vod/from/wjm3u8","isAdult":false},
              {"name":"电影天堂资源","url":"http://caiji.dyttzyapi.com/api.php/provide/vod","detail":"http://caiji.dyttzyapi.com"},
              {"name":"红牛资源（主力/无插播）","api":"https://www.hongniuzy2.com/api.php/provide/vod"}
            ]
        """.trimIndent()
        val result = CmsParser.parseBatchSourcesJson(json)
        assertTrue(result.isSuccess)
        val parsed = result.getOrThrow()
        assertEquals(3, parsed.size)
        assertEquals("无尽", parsed[0].name)
        assertEquals("https://api.wujinapi.me/api.php/provide/vod/from/wjm3u8", parsed[0].apiUrl)
        assertEquals("红牛资源（主力/无插播）", parsed[2].name)
        assertEquals("https://www.hongniuzy2.com/api.php/provide/vod", parsed[2].apiUrl)
    }

    @Test
    fun isCategoryFilterEffective_detectsWorkingAndIgnoredServerFilters() {
        fun sampleVod(id: String, typeName: String) = VodItem(
            sourceId = "s1",
            sourceName = "源1",
            vodId = id,
            vodName = "影片$id",
            vodPic = "",
            vodRemarks = "",
            typeName = typeName,
            vodYear = "2026",
            vodArea = ""
        )

        val latestIds = listOf("1", "2", "3", "4", "5")

        // 1. 返回空列表 -> 不生效
        assertFalse(
            CmsRepository.isCategoryFilterEffective(latestIds, emptyList(), "动作片")
        )

        // 2. 服务端忽略 t= 参数（前 5 条 vodId 与「最新」完全一致且类型不匹配）-> 不生效
        val ignoredResp = listOf(
            sampleVod("1", "大陆综艺"),
            sampleVod("2", "韩剧"),
            sampleVod("3", "动漫"),
            sampleVod("4", "日剧"),
            sampleVod("5", "泰剧")
        )
        assertFalse(
            CmsRepository.isCategoryFilterEffective(latestIds, ignoredResp, "动作片")
        )

        // 3. 返回内容匹配目标分类 -> 生效
        val validResp = listOf(
            sampleVod("101", "动作片"),
            sampleVod("102", "动作片"),
            sampleVod("103", "动作片")
        )
        assertTrue(
            CmsRepository.isCategoryFilterEffective(latestIds, validResp, "动作片")
        )

        // 4. 即使 vodId 与最新有重叠，但多数影片类型匹配目标分类 -> 生效
        val overlapMatchingResp = listOf(
            sampleVod("1", "欧美剧"),
            sampleVod("2", "欧美剧"),
            sampleVod("3", "欧美剧")
        )
        assertTrue(
            CmsRepository.isCategoryFilterEffective(latestIds, overlapMatchingResp, "欧美剧")
        )
    }
}
