package com.lifetracker.app.data

import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkoutWeeksTest {
    private val zone = ZoneOffset.UTC
    // A Saturday; its week began on Monday the 14th.
    private val today = LocalDate.of(2026, 12, 19)

    private fun w(day: LocalDate, minutes: Int, id: String = "w$day$minutes"): HcMetrics.Workout {
        val start = day.atStartOfDay(zone).plusHours(18).toInstant().toEpochMilli()
        return HcMetrics.Workout(id, "Walking", 79, start, start + minutes * 60_000L)
    }

    @Test
    fun weeksStartOnMonday() {
        val s = WorkoutWeeks.summary(
            listOf(w(LocalDate.of(2026, 12, 14), 30), w(LocalDate.of(2026, 12, 19), 45), w(LocalDate.of(2026, 12, 13), 60), w(LocalDate.of(2026, 12, 8), 20)),
            today, zone,
        )
        assertEquals(2, s.thisWeek.count)
        assertEquals(75, s.thisWeek.minutes)
        assertEquals(2, s.lastWeek.count)
        assertEquals(80, s.lastWeek.minutes)
    }

    @Test
    fun olderWeeksAreNotCounted() {
        val s = WorkoutWeeks.summary(listOf(w(LocalDate.of(2026, 11, 20), 30)), today, zone)
        assertEquals(0, s.thisWeek.count)
        assertEquals(0, s.lastWeek.count)
        assertNull(WorkoutWeeks.text(s))
    }

    @Test
    fun theTextReadsWell() {
        val s = WorkoutWeeks.summary(listOf(w(LocalDate.of(2026, 12, 15), 90), w(LocalDate.of(2026, 12, 9), 30)), today, zone)
        assertEquals("This week: 1 workout, 1h 30m. Last week: 1 workout, 30m.", WorkoutWeeks.text(s))
    }

    @Test
    fun anEmptyWeekIsSaidPlainly() {
        val s = WorkoutWeeks.summary(listOf(w(LocalDate.of(2026, 12, 9), 30)), today, zone)
        assertEquals("This week: no workouts. Last week: 1 workout, 30m.", WorkoutWeeks.text(s))
    }
}
