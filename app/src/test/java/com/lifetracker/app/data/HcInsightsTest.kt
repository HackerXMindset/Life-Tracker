package com.lifetracker.app.data

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class HcInsightsTest {
    private fun days(vararg v: Double?): List<HcMetrics.DayValue> =
        v.mapIndexed { i, x -> HcMetrics.DayValue(LocalDate.parse("2026-12-01").plusDays(i.toLong()), x) }

    @Test
    fun needsAWeekOfEarlierDays() {
        assertNull(HcInsights.usual(HcMetrics.Metric.RESTING, days(60.0, 61.0, 59.0, 60.0, 62.0, 61.0, 58.0)))
        assertNotNull(HcInsights.usual(HcMetrics.Metric.RESTING, days(60.0, 61.0, 59.0, 60.0, 62.0, 61.0, 60.0, 58.0)))
    }

    @Test
    fun comparesTheLatestDayWithTheEarlierAverage() {
        val u = HcInsights.usual(HcMetrics.Metric.RESTING, days(60.0, 60.0, 60.0, 60.0, 60.0, 60.0, 60.0, 54.0))!!
        assertEquals(54.0, u.value, 0.0)
        assertEquals(60.0, u.usual, 0.0)
        assertEquals("54 bpm, 6 lower than usual (60)", HcInsights.phrase(u))
    }

    @Test
    fun smallDifferencesAreTheUsual() {
        val u = HcInsights.usual(HcMetrics.Metric.RESTING, days(60.0, 60.0, 60.0, 60.0, 60.0, 60.0, 60.0, 60.5))!!
        assertEquals("61 bpm, about your usual (60)", HcInsights.phrase(u))
    }

    @Test
    fun daysWithoutDataAreSkipped() {
        val u = HcInsights.usual(HcMetrics.Metric.HRV, days(40.0, null, 40.0, 40.0, null, 40.0, 40.0, 40.0, 40.0, 52.0))!!
        assertEquals(7, u.daysUsed)
        assertEquals("52 ms, 12 higher than usual (40)", HcInsights.phrase(u))
    }
}
