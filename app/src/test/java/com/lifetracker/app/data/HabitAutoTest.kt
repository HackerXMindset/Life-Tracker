package com.lifetracker.app.data

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HabitAutoTest {
    private fun habit(kind: Int = HabitStats.KIND_YES_NO, raw: String = "{}", started: String = "2026-12-01", archived: Boolean = false) =
        HabitEntity("h", "Walk", "", "", 0, kind, 0, "", 1.0, 1.0, false, -1, 0, started, archived, 0, raw)

    @Test
    fun ruleRoundTripsThroughTheRecord() {
        val raw = HabitAuto.write("""{"name":"x"}""", HabitAuto.Rule(HabitAuto.Metric.SLEEP, 7.5))
        assertEquals(HabitAuto.Rule(HabitAuto.Metric.SLEEP, 7.5), HabitAuto.read(raw))
        assertTrue(raw.contains("\"name\""))
        assertNull(HabitAuto.read(HabitAuto.write(raw, null)))
        assertNull(HabitAuto.read("not json"))
    }

    @Test
    fun ruleIsMetFromTheDaysFacts() {
        val facts = HabitAuto.Facts(steps = 8200, sleepMin = 430, workoutMin = 25, workouts = 1)
        assertTrue(HabitAuto.met(HabitAuto.Rule(HabitAuto.Metric.STEPS, 8000.0), facts))
        assertFalse(HabitAuto.met(HabitAuto.Rule(HabitAuto.Metric.STEPS, 9000.0), facts))
        assertTrue(HabitAuto.met(HabitAuto.Rule(HabitAuto.Metric.SLEEP, 7.0), facts))
        assertFalse(HabitAuto.met(HabitAuto.Rule(HabitAuto.Metric.SLEEP, 7.5), facts))
        assertFalse(HabitAuto.met(HabitAuto.Rule(HabitAuto.Metric.WORKOUT_MIN, 30.0), facts))
        assertTrue(HabitAuto.met(HabitAuto.Rule(HabitAuto.Metric.WORKOUTS, 1.0), facts))
    }

    @Test
    fun onlyOpenDaysOfRunningHabitsAreTicked() {
        val day = LocalDate.parse("2026-12-10")
        assertTrue(HabitAuto.mayTick(habit(), day, null, false))
        assertFalse(HabitAuto.mayTick(habit(), day, CompletionEntity("h", "2026-12-10", 1.0, null), false))
        assertFalse(HabitAuto.mayTick(habit(), day, null, true))
        assertFalse(HabitAuto.mayTick(habit(), LocalDate.parse("2026-11-30"), null, false))
        assertFalse(HabitAuto.mayTick(habit(archived = true), day, null, false))
        assertFalse(HabitAuto.mayTick(habit(kind = HabitStats.KIND_RELAPSE), day, null, false))
    }

    @Test
    fun describesTheRule() {
        assertEquals("Steps 8000 steps or more", HabitAuto.describe(HabitAuto.Rule(HabitAuto.Metric.STEPS, 8000.0)))
        assertEquals("Sleep 7.5 hours or more", HabitAuto.describe(HabitAuto.Rule(HabitAuto.Metric.SLEEP, 7.5)))
    }
}
