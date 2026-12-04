package com.fitzy.webstream.player

/** What a tap on the video surface means. */
sealed interface TapAction {
    /** Show/hide the controls. Fires on the very first tap with no double-tap delay. */
    data object Toggle : TapAction

    /** Skip. [side] is -1 (back) or +1 (forward); [totalSec] accumulates over a chain of taps on one side. */
    data class Seek(val side: Int, val stepSec: Int, val totalSec: Int) : TapAction
}

/**
 * Classifies taps without delaying the first one: a lone tap toggles the controls immediately (no waiting for a
 * possible double-tap), a second tap within [doubleTapMs] starts a skip chain, and further taps within [chainMs]
 * of the last skip keep chaining (YouTube-style accumulating seconds).
 */
class TapTracker(private val doubleTapMs: Long = 300, private val chainMs: Long = 700) {
    private var lastTapAt = -NEVER
    private var lastSeekAt = -NEVER
    private var chainSide = 0
    private var chainTotal = 0

    fun onTap(nowMs: Long, side: Int, backSec: Int, fwdSec: Int): TapAction {
        val chaining = nowMs - lastSeekAt < chainMs
        val double = nowMs - lastTapAt < doubleTapMs
        lastTapAt = nowMs
        if (!chaining && !double) return TapAction.Toggle
        if (!chaining || side != chainSide) { chainTotal = 0; chainSide = side }
        val step = if (side < 0) backSec else fwdSec
        chainTotal += step
        lastSeekAt = nowMs
        return TapAction.Seek(side, step, chainTotal)
    }

    private companion object { const val NEVER = 1_000_000_000L }
}

/** Horizontal-swipe seek: [dragDp] of drag from [startMs], [dpPerSecond] dp per second, clamped to the media. */
fun dragSeekTarget(startMs: Long, dragDp: Float, durationMs: Long, dpPerSecond: Float = 12f): Long {
    val target = startMs + (dragDp / dpPerSecond * 1000f).toLong()
    return if (durationMs > 0) target.coerceIn(0L, durationMs) else target.coerceAtLeast(0L)
}

/** `m:ss`, or `h:mm:ss` from one hour up. Negative / unknown values render as `0:00`. */
fun formatTime(ms: Long): String {
    val total = (ms.coerceAtLeast(0L) / 1000)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** Rate limiter for live scrub seeks: every seek flushes the pipeline, so don't issue one per touch event. */
class Throttle(private val intervalMs: Long) {
    private var last = -NEVER
    fun tryAcquire(nowMs: Long): Boolean {
        if (nowMs - last < intervalMs) return false
        last = nowMs
        return true
    }

    private companion object { const val NEVER = 1_000_000_000L }
}

object ControlsPolicy {
    const val AUTO_HIDE_MS = 3_000L

    /**
     * How long until the controls hide themselves, or null to keep them up. They only auto-hide while playing:
     * paused, scrubbing, a dialog open or an error showing all pin them on screen.
     */
    fun autoHideDelayMs(visible: Boolean, playing: Boolean, busy: Boolean, hasError: Boolean): Long? =
        if (visible && playing && !busy && !hasError) AUTO_HIDE_MS else null
}
