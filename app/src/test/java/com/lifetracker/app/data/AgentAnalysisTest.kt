package com.lifetracker.app.data

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentAnalysisTest {
    private val utc = ZoneId.of("UTC")

    private fun days(from: String, vararg v: Double): Map<String, Double> {
        val start = LocalDate.parse(from)
        return v.indices.associate { start.plusDays(it.toLong()).toString() to v[it] }
    }

    @Test
    fun aStretchAcrossMidnightIsSplit() {
        val start = LocalDate.parse("2026-12-01").atTime(23, 0).atZone(utc).toInstant().toEpochMilli()
        val end = LocalDate.parse("2026-12-02").atTime(1, 30).atZone(utc).toInstant().toEpochMilli()
        val parts = AgentAnalysis.splitByDay(start, end, utc)
        assertEquals(listOf("2026-12-01" to 3_600_000L, "2026-12-02" to 5_400_000L), parts)
        assertTrue(AgentAnalysis.splitByDay(end, start, utc).isEmpty())
    }

    @Test
    fun zeroFillGivesEveryDayAValue() {
        val out = AgentAnalysis.zeroFill(mapOf("2026-12-02" to 5.0), LocalDate.parse("2026-12-01"), LocalDate.parse("2026-12-03"))
        assertEquals(listOf(0.0, 5.0, 0.0), out.values.toList())
    }

    @Test
    fun correlationIsPlusOneForTheSameAndMinusOneForOpposite() {
        val a = listOf(1.0, 2.0, 3.0, 4.0)
        assertEquals(1.0, AgentAnalysis.correlation(a, listOf(2.0, 4.0, 6.0, 8.0))!!, 1e-9)
        assertEquals(-1.0, AgentAnalysis.correlation(a, listOf(8.0, 6.0, 4.0, 2.0))!!, 1e-9)
        assertNull(AgentAnalysis.correlation(a, listOf(5.0, 5.0, 5.0, 5.0)))
        assertNull(AgentAnalysis.correlation(listOf(1.0), listOf(1.0)))
    }

    @Test
    fun strengthWords() {
        assertEquals("no real link", AgentAnalysis.strength(0.1))
        assertEquals("weak negative", AgentAnalysis.strength(-0.3))
        assertEquals("moderate positive", AgentAnalysis.strength(0.5))
        assertEquals("very strong positive", AgentAnalysis.strength(0.95))
    }

    @Test
    fun medianOfOddAndEven() {
        assertEquals(3.0, AgentAnalysis.median(listOf(5.0, 1.0, 3.0)), 0.0)
        assertEquals(2.5, AgentAnalysis.median(listOf(4.0, 1.0, 2.0, 3.0)), 0.0)
    }

    @Test
    fun numbersAreWrittenShort() {
        assertEquals("6,420", AgentAnalysis.fmt(6420.0))
        assertEquals("7", AgentAnalysis.fmt(7.0))
        assertEquals("7.4", AgentAnalysis.fmt(7.44))
        assertEquals("150", AgentAnalysis.fmt(150.2))
    }

    @Test
    fun describeGivesAverageLowestHighest() {
        val s = AgentAnalysis.Series("steps", "steps", days("2026-12-01", 1000.0, 3000.0, 2000.0))
        val text = AgentAnalysis.describe(s, "2026-12-01", "2026-12-03")
        assertTrue(text, text.contains("3 days with data"))
        assertTrue(text, text.contains("average 2,000"))
        assertTrue(text, text.contains("lowest 1,000 (1 Dec"))
        assertTrue(text, text.contains("highest 3,000 (2 Dec"))
    }

    @Test
    fun describeWithNoDataSaysSo() {
        val s = AgentAnalysis.Series("sleep_h", "h", emptyMap())
        assertTrue(AgentAnalysis.describe(s, "2026-12-01", "2026-12-03").contains("no data"))
    }

    @Test
    fun pairNeedsEnoughDays() {
        val a = AgentAnalysis.Series("a", "", days("2026-12-01", 1.0, 2.0, 3.0))
        val b = AgentAnalysis.Series("b", "", days("2026-12-01", 3.0, 2.0, 1.0))
        assertTrue(AgentAnalysis.pair(a, b, "2026-12-01", "2026-12-03").contains("too few"))
    }

    @Test
    fun pairFindsALinkAndSplitsAtTheMedian() {
        val a = AgentAnalysis.Series("sleep_h", "h", days("2026-12-01", 5.0, 6.0, 7.0, 8.0, 9.0, 5.5, 6.5, 7.5, 8.5, 9.5))
        val b = AgentAnalysis.Series("spent", "", days("2026-12-01", 900.0, 800.0, 600.0, 400.0, 200.0, 850.0, 700.0, 500.0, 300.0, 100.0))
        val text = AgentAnalysis.pair(a, b, "2026-12-01", "2026-12-10")
        assertTrue(text, text.contains("r = -0."))
        assertTrue(text, text.contains("negative"))
        assertTrue(text, text.contains("above 7"))
    }

    @Test
    fun pairOfAFlatMetricIsExplained() {
        val a = AgentAnalysis.Series("a", "", days("2026-12-01", 1.0, 2.0, 3.0, 4.0, 5.0, 6.0, 7.0, 8.0))
        val b = AgentAnalysis.Series("b", "", days("2026-12-01", 4.0, 4.0, 4.0, 4.0, 4.0, 4.0, 4.0, 4.0))
        assertTrue(AgentAnalysis.pair(a, b, "2026-12-01", "2026-12-08").contains("hardly changes"))
    }

    @Test
    fun reportHasEachMetricATableAndPairs() {
        val a = AgentAnalysis.Series("steps", "steps", days("2026-12-01", 100.0, 200.0, 300.0, 400.0, 500.0, 600.0, 700.0, 800.0))
        val b = AgentAnalysis.Series("kcal", "kcal", days("2026-12-01", 1800.0, 2000.0, 1700.0, 2200.0, 1900.0, 2100.0, 1600.0, 2300.0))
        val text = AgentAnalysis.report(listOf(a, b), "2026-12-01", "2026-12-08")
        assertTrue(text, text.startsWith("ANALYSIS 2026-12-01 to 2026-12-08 (8 days)"))
        assertTrue(text, text.contains("steps: 8 days with data"))
        assertTrue(text, text.contains("kcal: 8 days with data"))
        assertTrue(text, text.contains("Day by day (steps | kcal)"))
        assertTrue(text, text.contains("steps and kcal: r ="))
        assertTrue(text, text.contains("not proof"))
    }

    @Test
    fun aLongPeriodHasNoDayTableButHasMonths() {
        val a = AgentAnalysis.Series("steps", "steps", days("2026-10-01", *DoubleArray(80) { 1000.0 + it }))
        val text = AgentAnalysis.report(listOf(a), "2026-10-01", "2026-12-19")
        assertTrue(text, !text.contains("Day by day"))
        assertTrue(text, text.contains("By month"))
        assertTrue(text, text.contains("By weekday"))
        assertTrue(text, text.contains("Trend"))
    }

    @Test
    fun bedtimesAcrossMidnightAverageSensibly() {
        // 23:30 and 00:30 average to midnight, not to noon.
        val avg = AgentSenses.averageClock(listOf(23 * 60 + 30, 30), 12 * 60)
        assertEquals(0, avg)
    }

    @Test
    fun metricsBelongToAreas() {
        assertEquals(AgentArea.DEVICE, AgentSenses.areaOfMetric("steps"))
        assertEquals(AgentArea.DEVICE, AgentSenses.areaOfMetric("app:Instagram"))
        assertEquals(AgentArea.MONEY, AgentSenses.areaOfMetric("category:Food"))
        assertEquals(AgentArea.HABITS, AgentSenses.areaOfMetric("habit:Gym"))
        assertEquals(AgentArea.PLACES, AgentSenses.areaOfMetric("place:Home"))
        assertNull(AgentSenses.areaOfMetric("mood"))
    }

    @Test
    fun newLookupsAreAccepted() {
        val today = LocalDate.parse("2026-12-07")
        assertNotNull(AgentLookups.clean(AgentLookup("steps", "2026-11-01", "2026-12-01"), today))
        assertNotNull(AgentLookups.clean(AgentLookup("rules", "2026-11-01", "2026-12-01"), today))
        assertNull(AgentLookups.clean(AgentLookup("steps", "nope", "2026-12-01"), today))
        assertNull(AgentLookups.clean(AgentLookup("weather", "2026-11-01", "2026-12-01"), today))
    }

    @Test
    fun aDayLookupNeedsOneDateAndGoalsNone() {
        val today = LocalDate.parse("2026-12-07")
        val day = AgentLookups.clean(AgentLookup("day", "2026-12-03", ""), today)!!
        assertEquals("2026-12-03", day.from)
        assertEquals("2026-12-03", day.to)
        assertNull(AgentLookups.clean(AgentLookup("day", "", ""), today))
        assertEquals("2026-12-07", AgentLookups.clean(AgentLookup("goals", "", ""), today)!!.from)
    }

    @Test
    fun aSeriesLookupKeepsItsMetricsAndNeedsAtLeastOne() {
        val today = LocalDate.parse("2026-12-07")
        val ok = AgentLookups.clean(AgentLookup("series", "2026-11-01", "2026-12-01", metrics = listOf("steps", " sleep_h ", "steps")), today)!!
        assertEquals(listOf("steps", "sleep_h"), ok.metrics)
        assertNull(AgentLookups.clean(AgentLookup("series", "2026-11-01", "2026-12-01"), today))
    }

    @Test
    fun theModelsSeriesLookupIsParsed() {
        val turn = AgentRules.parse(
            """{"reply":"","actions":[],"lookup":[{"what":"series","from":"2026-11-01","to":"2026-12-01","metrics":["steps","spent"]}]}""",
            { "id" },
        )
        assertEquals(1, turn.lookups.size)
        assertEquals(listOf("steps", "spent"), turn.lookups[0].metrics)
    }

    @Test
    fun thePromptTeachesTheNewLookups() {
        val p = AgentRules.prompt("snap", emptyList(), "hi", "2026-12-07", "Mon 10:00", false)
        assertTrue(p.contains("\"series\""))
        assertTrue(p.contains("sleep_h"))
        assertTrue(p.contains("\"day\""))
    }
}
