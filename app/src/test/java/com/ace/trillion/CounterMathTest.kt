package com.ace.trillion

import org.junit.Assert.assertEquals
import org.junit.Test

class CounterMathTest {
    private val base = CounterState(
        running = true,
        base = 100L,
        anchorWall = 1_000_000L,
        anchorElapsed = 50_000L,
        bootCount = 7
    )

    @Test
    fun countsOnePerSecondSameBoot() {
        // 10.9 seconds later, same boot, even if the wall clock jumped by an hour
        val got = CounterMath.resolve(base, 1_000_000L + 3_600_000L, 50_000L + 10_900L, 7)
        assertEquals(110L, got)
    }

    @Test
    fun catchesUpAfterRebootUsingWallClock() {
        // phone off for 2 hours, boot count changed and elapsed reset to 5s
        val got = CounterMath.resolve(base, 1_000_000L + 2L * 3_600_000L, 5_000L, 8)
        assertEquals(100L + 7200L, got)
    }

    @Test
    fun backwardsClockChangeNeverLosesCount() {
        // after reboot, wall clock set back one hour
        val got = CounterMath.resolve(base, 1_000_000L - 3_600_000L, 5_000L, 8)
        assertEquals(100L, got)
    }

    @Test
    fun pausedStaysFrozen() {
        val paused = base.copy(running = false)
        val got = CounterMath.resolve(paused, 9_999_999L, 9_999_999L, 7)
        assertEquals(100L, got)
    }

    @Test
    fun neverPassesOneTrillion() {
        val huge = base.copy(base = TARGET - 5L)
        val got = CounterMath.resolve(huge, 1_000_000L + 60_000L, 50_000L + 60_000L, 7)
        assertEquals(TARGET, got)
    }

    @Test
    fun formatsCompactAndPercent() {
        assertEquals("0", compact(0L))
        assertEquals("999", compact(999L))
        assertEquals("1.00K", compact(1_000L))
        assertEquals("12.3B", compact(12_345_678_901L))
        assertEquals("1.00T", compact(1_000_000_000_000L))
        assertEquals("0%", percentText(0L))
        assertEquals("0.0000000001%", percentText(1L))
        assertEquals("100%", percentText(TARGET))
    }
}
