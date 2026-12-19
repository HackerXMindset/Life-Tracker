package com.lifetracker.app.data

import java.time.DayOfWeek
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HabitInsightsTest {
    // A Saturday.
    private val today = LocalDate.of(2026, 12, 19)

    @Test
    fun ratesCountDoneAgainstMissed() {
        // Every second day done over the whole time.
        val r = HabitInsights.report({ if (it.toEpochDay() % 2 == 0L) DayKind.DONE else DayKind.MISSED }, today)
        assertEquals(30, r.last30.counted)
        assertEquals(15, r.last30.done)
        assertEquals(50, r.last30.percent)
        assertEquals(90, r.last90.counted)
    }

    @Test
    fun pausedOffAndEarlierDaysAreLeftOut() {
        val r = HabitInsights.report({
            when {
                it.isBefore(today.minusDays(9)) -> DayKind.BEFORE
                it.dayOfWeek == DayOfWeek.SUNDAY -> DayKind.OFF
                it.dayOfWeek == DayOfWeek.MONDAY -> DayKind.PAUSED
                else -> DayKind.DONE
            }
        }, today)
        // Ten days from the 10th back to today; Sunday and Monday are left out.
        assertEquals(8, r.last30.counted)
        assertEquals(r.last30.counted, r.last30.done)
    }

    @Test
    fun todayNotDoneYetIsNotAMiss() {
        val r = HabitInsights.report({ if (it == today) DayKind.MISSED else DayKind.DONE }, today)
        assertEquals(29, r.last30.counted)
        assertEquals(100, r.last30.percent)
    }

    @Test
    fun todayDoneCounts() {
        val r = HabitInsights.report({ DayKind.DONE }, today)
        assertEquals(30, r.last30.counted)
    }

    @Test
    fun bestAndHardestWeekdayNeedARealDifference() {
        val r = HabitInsights.report({ if (it.dayOfWeek == DayOfWeek.SATURDAY) DayKind.MISSED else DayKind.DONE }, today.minusDays(1))
        assertEquals(DayOfWeek.SATURDAY, r.worst)
        assertEquals(true, r.best != null && r.best != DayOfWeek.SATURDAY)
        val flat = HabitInsights.report({ DayKind.DONE }, today)
        assertNull(flat.best)
        assertNull(flat.worst)
    }

    @Test
    fun aWeekdayNeedsEnoughDaysToBeJudged() {
        // Only 20 days of history: each weekday has under four counted days.
        val r = HabitInsights.report({ if (it.isBefore(today.minusDays(19))) DayKind.BEFORE else if (it.dayOfWeek == DayOfWeek.SATURDAY) DayKind.MISSED else DayKind.DONE }, today.minusDays(1))
        assertNull(r.worst)
    }
}
