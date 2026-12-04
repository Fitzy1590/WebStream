package com.fitzy.webstream

import com.fitzy.webstream.player.ControlsPolicy
import com.fitzy.webstream.player.TapAction
import com.fitzy.webstream.player.TapTracker
import com.fitzy.webstream.player.Throttle
import com.fitzy.webstream.player.dragSeekTarget
import com.fitzy.webstream.player.formatTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerLogicTest {
    @Test fun firstTapTogglesInstantly() {
        assertEquals(TapAction.Toggle, TapTracker().onTap(5_000, 1, 10, 10))
    }

    @Test fun quickSecondTapStartsSkipChain() {
        val t = TapTracker()
        t.onTap(5_000, 1, 10, 30)
        assertEquals(TapAction.Seek(1, 30, 30), t.onTap(5_200, 1, 10, 30))
    }

    @Test fun slowSecondTapIsAnotherToggle() {
        val t = TapTracker()
        t.onTap(5_000, 1, 10, 10)
        assertEquals(TapAction.Toggle, t.onTap(5_400, 1, 10, 10))
    }

    @Test fun chainAccumulatesThenResetsOnSideChange() {
        val t = TapTracker()
        t.onTap(0, 1, 10, 10)
        assertEquals(TapAction.Seek(1, 10, 10), t.onTap(100, 1, 10, 10))
        assertEquals(TapAction.Seek(1, 10, 20), t.onTap(600, 1, 10, 10))
        assertEquals(TapAction.Seek(-1, 5, 5), t.onTap(1_000, -1, 5, 10))
    }

    @Test fun chainExpiresAfterWindow() {
        val t = TapTracker()
        t.onTap(0, 1, 10, 10); t.onTap(100, 1, 10, 10)
        assertEquals(TapAction.Toggle, t.onTap(2_000, 1, 10, 10))
    }

    @Test fun dragSeekIsClampedToMedia() {
        assertEquals(10_000, dragSeekTarget(0, 120f, 60_000))   // 12 dp/s -> 10 s
        assertEquals(0, dragSeekTarget(5_000, -1_000f, 60_000))
        assertEquals(60_000, dragSeekTarget(50_000, 1_000f, 60_000))
        assertEquals(0, dragSeekTarget(1_000, -600f, -1))        // unknown duration: only floor at 0
        assertEquals(51_000, dragSeekTarget(1_000, 600f, -1))
    }

    @Test fun timeFormatting() {
        assertEquals("0:00", formatTime(-5))
        assertEquals("0:59", formatTime(59_999))
        assertEquals("1:05", formatTime(65_000))
        assertEquals("1:01:01", formatTime(3_661_000))
    }

    @Test fun throttleLimitsRate() {
        val th = Throttle(80)
        assertTrue(th.tryAcquire(0))
        assertFalse(th.tryAcquire(50))
        assertTrue(th.tryAcquire(80))
    }

    @Test fun controlsAutoHideOnlyWhilePlayingAndIdle() {
        assertEquals(3_000L, ControlsPolicy.autoHideDelayMs(visible = true, playing = true, busy = false, hasError = false))
        assertNull(ControlsPolicy.autoHideDelayMs(visible = true, playing = false, busy = false, hasError = false))
        assertNull(ControlsPolicy.autoHideDelayMs(visible = true, playing = true, busy = true, hasError = false))
        assertNull(ControlsPolicy.autoHideDelayMs(visible = true, playing = true, busy = false, hasError = true))
        assertNull(ControlsPolicy.autoHideDelayMs(visible = false, playing = true, busy = false, hasError = false))
    }
}
