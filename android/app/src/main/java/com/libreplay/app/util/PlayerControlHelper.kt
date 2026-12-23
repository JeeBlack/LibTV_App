package com.libreplay.app.util

import com.libreplay.app.data.model.PlayerSettings
import kotlin.math.abs
import kotlin.math.roundToInt

enum class DragAxis { HORIZONTAL_SEEK, LEFT_BRIGHTNESS, RIGHT_VOLUME }

/**
 * 播放器手势调节、跳过片头/片尾校验与自动触发判定的纯 Kotlin 业务逻辑工具类。
 */
object PlayerControlHelper {
    const val MIN_SKIP_SEC: Int = PlayerSettings.MIN_SKIP_SEC
    const val MAX_SKIP_SEC: Int = PlayerSettings.MAX_SKIP_SEC

    fun validateSkipSeconds(raw: String): Pair<Int?, String?> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return null to "请输入 $MIN_SKIP_SEC-$MAX_SKIP_SEC 之间的整数"
        }
        val value = trimmed.toIntOrNull()
            ?: return null to "仅支持输入整数秒数"
        if (value !in MIN_SKIP_SEC..MAX_SKIP_SEC) {
            return null to "秒数必须在 $MIN_SKIP_SEC-$MAX_SKIP_SEC 之间"
        }
        return value to null
    }

    fun clampSkipSeconds(seconds: Int): Int {
        return seconds.coerceIn(MIN_SKIP_SEC, MAX_SKIP_SEC)
    }

    fun resolveGestureAxis(
        startX: Float,
        containerWidth: Float,
        totalDx: Float,
        totalDy: Float
    ): DragAxis {
        return if (abs(totalDx) > abs(totalDy)) {
            DragAxis.HORIZONTAL_SEEK
        } else if (startX < containerWidth / 2f) {
            DragAxis.LEFT_BRIGHTNESS
        } else {
            DragAxis.RIGHT_VOLUME
        }
    }

    fun computeBrightness(
        startBrightness: Float,
        totalDy: Float,
        containerHeight: Float
    ): Float {
        val delta = -totalDy / (containerHeight.coerceAtLeast(1f) * 0.75f)
        return (startBrightness + delta).coerceIn(0.01f, 1f)
    }

    fun computeVolume(
        startVolumeRatio: Float,
        totalDy: Float,
        containerHeight: Float,
        maxVolume: Int
    ): Pair<Float, Int> {
        val delta = -totalDy / (containerHeight.coerceAtLeast(1f) * 0.75f)
        val nextRatio = (startVolumeRatio + delta).coerceIn(0f, 1f)
        val safeMax = maxVolume.coerceAtLeast(1)
        val targetVol = (nextRatio * safeMax).roundToInt().coerceIn(0, safeMax)
        return nextRatio to targetVol
    }

    fun computeSeekTarget(
        startPositionMs: Long,
        durationMs: Long,
        totalDx: Float,
        containerWidth: Float
    ): Pair<Long, Long> {
        if (durationMs <= 0L) return startPositionMs.coerceAtLeast(0L) to 0L
        val seekRangeMs = minOf(durationMs, 180_000L).coerceAtLeast(minOf(durationMs, 15_000L))
        val rawDeltaMs = ((totalDx / containerWidth.coerceAtLeast(1f)) * seekRangeMs).toLong()
        val targetMs = (startPositionMs + rawDeltaMs).coerceIn(0L, durationMs)
        return targetMs to (targetMs - startPositionMs)
    }

    fun computeAutoSkipIntroTargetMs(
        skipIntroSec: Int,
        durationMs: Long,
        currentPositionMs: Long,
        startedFromBeginning: Boolean,
        alreadySkipped: Boolean
    ): Long? {
        if (skipIntroSec <= 0 || !startedFromBeginning || alreadySkipped) return null
        val introMs = skipIntroSec * 1000L
        if (durationMs <= introMs + 10_000L) return null
        if (currentPositionMs >= introMs) return null
        return introMs
    }

    fun shouldAutoSkipOutro(
        skipOutroSec: Int,
        skipIntroSec: Int,
        durationMs: Long,
        currentPositionMs: Long,
        isPlaying: Boolean,
        alreadySkipped: Boolean
    ): Boolean {
        if (skipOutroSec <= 0 || !isPlaying || alreadySkipped) return false
        val outroMs = skipOutroSec * 1000L
        if (durationMs <= (skipOutroSec + 15L) * 1000L) return false
        val outroStartMs = durationMs - outroMs
        val introGuardMs = skipIntroSec * 1000L
        return currentPositionMs >= outroStartMs && currentPositionMs > introGuardMs
    }
}
