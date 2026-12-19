package com.lifetracker.app.data

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HabitPauseForTest {
    private val today = LocalDate.parse("2026-12-19")

    @Test
    fun pausesForTheGivenDaysIncludingToday() {
        val raw = HabitPauses.pauseFor("{}", 3, today)
        assertTrue(HabitPauses.isInPause(raw, today, today))
        assertTrue(HabitPauses.isInPause(raw, LocalDate.parse("2026-12-21"), today))
        assertFalse(HabitPauses.isInPause(raw, LocalDate.parse("2026-12-22"), today))
        assertFalse(HabitPauses.isPaused(raw))
    }

    @Test
    fun nothingIsAddedWhileAnOpenHolidayIsGoing() {
        val open = HabitPauses.setPaused("{}", true, today)
        assertEquals(open, HabitPauses.pauseFor(open, 7, today))
    }

    @Test
    fun anOverlappingHolidayIsJoined() {
        val first = HabitPauses.pauseFor("{}", 7, LocalDate.parse("2026-12-15")) // 15 to 21
        val joined = HabitPauses.pauseFor(first, 7, today) // 19 to 25
        assertTrue(HabitPauses.isInPause(joined, LocalDate.parse("2026-12-15"), today))
        assertTrue(HabitPauses.isInPause(joined, LocalDate.parse("2026-12-25"), today))
        assertFalse(HabitPauses.isInPause(joined, LocalDate.parse("2026-12-26"), today))
        assertEquals(1, org.json.JSONObject(joined).getJSONArray("vacations").length())
    }

    @Test
    fun zeroDaysChangesNothing() {
        assertEquals("{}", HabitPauses.pauseFor("{}", 0, today))
    }
}
