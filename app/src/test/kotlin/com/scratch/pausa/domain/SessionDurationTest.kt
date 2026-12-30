package com.scratch.pausa.domain

import com.scratch.pausa.domain.model.SessionDurationPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionDurationTest {

    @Test
    fun customStops_areSortedUniqueAndWithinValidRange() {
        val stops = SessionDurationPreset.CUSTOM_STOPS
        assertEquals(stops.sorted(), stops)
        assertEquals(stops.distinct().size, stops.size)
        assertEquals(SessionDurationPreset.MIN_CUSTOM_MINUTES, stops.first())
        assertEquals(SessionDurationPreset.MAX_CUSTOM_MINUTES, stops.last())
        assertTrue(stops.all { SessionDurationPreset.isValidDurationMinutes(it) })
        assertFalse(SessionDurationPreset.isValidDurationMinutes(4))
        assertFalse(SessionDurationPreset.isValidDurationMinutes(481))
    }

    @Test
    fun nearestStopIndex_andFormatting_areNatural() {
        assertEquals(0, SessionDurationPreset.nearestStopIndex(5))
        assertEquals(SessionDurationPreset.CUSTOM_STOPS.indexOf(90), SessionDurationPreset.nearestStopIndex(88))
        assertEquals(SessionDurationPreset.CUSTOM_STOPS.indexOf(300), SessionDurationPreset.nearestStopIndex(300))
        assertEquals(SessionDurationPreset.CUSTOM_STOPS.lastIndex, SessionDurationPreset.nearestStopIndex(600))

        assertEquals("15 minutes", SessionDurationPreset.formatMinutes(15))
        assertEquals("1 hour", SessionDurationPreset.formatMinutes(60))
        assertEquals("1 hour 30 minutes", SessionDurationPreset.formatMinutes(90))
        assertEquals("2 hours", SessionDurationPreset.formatMinutes(120))
        assertEquals("2 hours 30 minutes", SessionDurationPreset.formatMinutes(150))
        assertEquals("4 hours", SessionDurationPreset.formatMinutes(240))
        assertEquals("8 hours", SessionDurationPreset.formatMinutes(480))

        assertEquals("20m", SessionDurationPreset.formatCompact(20))
        assertEquals("1h", SessionDurationPreset.formatCompact(60))
        assertEquals("1h 30m", SessionDurationPreset.formatCompact(90))
        assertEquals("8h", SessionDurationPreset.formatCompact(480))
    }
}
