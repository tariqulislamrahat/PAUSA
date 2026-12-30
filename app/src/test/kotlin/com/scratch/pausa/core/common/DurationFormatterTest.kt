package com.scratch.pausa.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DurationFormatterTest {

    @Test
    fun formatCountdown_handlesShortLongExtendedAndMultiDigitHours() {
        assertEquals("00:00", DurationFormatter.formatCountdown(0L))
        assertEquals("00:00", DurationFormatter.formatCountdown(-5_000L))
        assertEquals("00:01", DurationFormatter.formatCountdown(1L))
        assertEquals("05:30", DurationFormatter.formatCountdown(330_000L))
        assertEquals("59:59", DurationFormatter.formatCountdown(3_599_000L))
        assertEquals("01:30:00", DurationFormatter.formatCountdown(5_400_000L))
        assertEquals("07:59:34", DurationFormatter.formatCountdown((7 * 3600L + 59 * 60L + 34L) * 1000L))
        assertEquals("24:00:00", DurationFormatter.formatCountdown(24 * 3600L * 1000L))
        assertEquals("100:00:00", DurationFormatter.formatCountdown(100 * 3600L * 1000L))
    }

    @Test
    fun msUntilNextSecond_alignsCleanlyWithinBounds() {
        assertEquals(1_000L, DurationFormatter.msUntilNextSecond(5_000L))
        assertEquals(250L, DurationFormatter.msUntilNextSecond(5_250L))
        assertEquals(50L, DurationFormatter.msUntilNextSecond(5_005L))
        assertEquals(1_000L, DurationFormatter.msUntilNextSecond(0L))
        assertTrue(DurationFormatter.msUntilNextSecond(1_999L) in 50L..1_000L)
    }

    @Test
    fun formatNotificationRemaining_usesMinutePrecision() {
        assertEquals("Finishing…", DurationFormatter.formatNotificationRemaining(0L))
        assertEquals("Less than a minute left", DurationFormatter.formatNotificationRemaining(42_000L))
        assertEquals("30 min left", DurationFormatter.formatNotificationRemaining(30 * 60_000L))
        assertEquals("1h 30m left", DurationFormatter.formatNotificationRemaining(90 * 60_000L))
        assertEquals("24h left", DurationFormatter.formatNotificationRemaining(24 * 3600_000L))
        assertEquals("100h left", DurationFormatter.formatNotificationRemaining(100 * 3600_000L))
    }
}
