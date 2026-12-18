package com.lifetracker.app.data

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentHealthTest {
    @Test
    fun metricLineGivesAverageAndRange() {
        val line = AgentHealth.metricLine("Resting heart rate", "bpm", 0, HcMetrics.Stats(58.0, 54.0, 63.0, 12))
        assertEquals("Resting heart rate: average 58 bpm, lowest 54, highest 63, on 12 days.", line)
    }

    @Test
    fun metricLineWithoutDataSaysSo() {
        assertEquals("Blood oxygen: no data in this period.", AgentHealth.metricLine("Blood oxygen", "%", 1, null))
        assertTrue(AgentHealth.metricLine("Steps", "steps", 0, HcMetrics.Stats(1.0, 1.0, 1.0, 1)).endsWith("on 1 day."))
    }

    @Test
    fun workoutLineShowsDateTitleTimeAndHeartRate() {
        assertEquals("2026-12-16 Walking 45m, average 112 bpm", AgentHealth.workoutLine(LocalDate.parse("2026-12-16"), "Walking", 45.0, 111.6))
        assertEquals("2026-12-16 Yoga 1h 05m", AgentHealth.workoutLine(LocalDate.parse("2026-12-16"), "Yoga", 65.0, null))
    }

    @Test
    fun bandMetricsAreKnownToTheAnalysis() {
        assertEquals(AgentArea.DEVICE, AgentSenses.areaOfMetric("hrv"))
        assertEquals(AgentArea.DEVICE, AgentSenses.areaOfMetric("workout_min"))
        assertEquals(AgentArea.DEVICE, AgentSenses.areaOfLookup("health"))
        assertTrue(AgentSenses.METRIC_HELP.contains("hr_resting"))
    }
}
