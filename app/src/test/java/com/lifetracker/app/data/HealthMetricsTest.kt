package com.lifetracker.app.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthMetricsTest {
    private val utc = ZoneId.of("UTC")
    private fun ms(s: String) = Instant.parse(s).toEpochMilli()
    private fun row(start: String, end: String, json: String) = HcMetrics.Row(ms(start), ms(end), JSONObject(json))

    @Test
    fun stepsAddUpPerDay() {
        val rows = listOf(
            row("2026-12-16T05:00:00Z", "2026-12-16T05:10:00Z", """{"count":100}"""),
            row("2026-12-16T18:00:00Z", "2026-12-16T18:10:00Z", """{"count":250}"""),
            row("2026-12-17T01:00:00Z", "2026-12-17T01:10:00Z", """{"count":40}"""),
        )
        val days = HcMetrics.daily(HcMetrics.Metric.STEPS, rows, utc, LocalDate.parse("2026-12-15"), LocalDate.parse("2026-12-17"))
        assertEquals(3, days.size)
        assertNull(days[0].value)
        assertEquals(350.0, days[1].value!!, 0.001)
        assertEquals(40.0, days[2].value!!, 0.001)
        assertEquals(LocalDate.parse("2026-12-17"), HcMetrics.latest(days)!!.day)
    }

    @Test
    fun dayBoundaryFollowsTheZone() {
        // 23:30 UTC is already the next day in India.
        val rows = listOf(row("2026-12-16T23:30:00Z", "2026-12-16T23:40:00Z", """{"count":10}"""))
        val ist = ZoneId.of("Asia/Calcutta")
        val days = HcMetrics.daily(HcMetrics.Metric.STEPS, rows, ist, LocalDate.parse("2026-12-16"), LocalDate.parse("2026-12-17"))
        assertNull(days[0].value)
        assertEquals(10.0, days[1].value!!, 0.001)
    }

    @Test
    fun heartRateGivesAverageLowAndHigh() {
        val json = """{"samples":[{"time":"2026-12-16T05:00:00Z","beatsPerMinute":60},{"time":"2026-12-16T05:01:00Z","beatsPerMinute":80},{"time":"2026-12-16T05:02:00Z","beatsPerMinute":100}]}"""
        val d = HcMetrics.daily(HcMetrics.Metric.HEART, listOf(row("2026-12-16T05:00:00Z", "2026-12-16T05:02:00Z", json)), utc, LocalDate.parse("2026-12-16"), LocalDate.parse("2026-12-16"))[0]
        assertEquals(80.0, d.value!!, 0.001)
        assertEquals(60.0, d.low!!, 0.001)
        assertEquals(100.0, d.high!!, 0.001)
        assertEquals(3, d.n)
    }

    @Test
    fun distanceIsKilometresAndWeightIsKilograms() {
        val km = HcMetrics.readings(HcMetrics.Metric.DISTANCE, row("2026-12-16T05:00:00Z", "2026-12-16T05:10:00Z", """{"distance":1750.0}"""))
        assertEquals(1.75, km[0].v, 0.0001)
        val kg = HcMetrics.readings(HcMetrics.Metric.WEIGHT, row("2026-12-16T05:00:00Z", "2026-12-16T05:00:00Z", """{"weight":84000.0}"""))
        assertEquals(84.0, kg[0].v, 0.0001)
    }

    @Test
    fun lastValueOfTheDayWins() {
        val rows = listOf(
            row("2026-12-16T05:00:00Z", "2026-12-16T05:00:00Z", """{"weight":85000.0}"""),
            row("2026-12-16T20:00:00Z", "2026-12-16T20:00:00Z", """{"weight":84000.0}"""),
        )
        val d = HcMetrics.daily(HcMetrics.Metric.WEIGHT, rows, utc, LocalDate.parse("2026-12-16"), LocalDate.parse("2026-12-16"))[0]
        assertEquals(84.0, d.value!!, 0.001)
    }

    @Test
    fun bloodPressureKeepsBothNumbers() {
        val d = HcMetrics.daily(
            HcMetrics.Metric.PRESSURE,
            listOf(row("2026-12-16T05:00:00Z", "2026-12-16T05:00:00Z", """{"systolic":128.0,"diastolic":83.0}""")),
            utc, LocalDate.parse("2026-12-16"), LocalDate.parse("2026-12-16"),
        )[0]
        assertEquals(128.0, d.value!!, 0.001)
        assertEquals(83.0, d.low!!, 0.001)
    }

    @Test
    fun sleepStagesAddUpAndCountOnTheWakeDay() {
        val json = """{"stages":[
            {"startTime":"2026-12-15T22:00:00Z","endTime":"2026-12-15T23:00:00Z","stage":4},
            {"startTime":"2026-12-15T23:00:00Z","endTime":"2026-12-16T00:30:00Z","stage":5},
            {"startTime":"2026-12-16T00:30:00Z","endTime":"2026-12-16T01:00:00Z","stage":6},
            {"startTime":"2026-12-16T01:00:00Z","endTime":"2026-12-16T01:10:00Z","stage":1}]}"""
        val r = row("2026-12-15T22:00:00Z", "2026-12-16T01:10:00Z", json)
        val s = HcMetrics.sleep(r)
        assertTrue(s.hasStages)
        assertEquals(60.0, s.lightMin, 0.001)
        assertEquals(90.0, s.deepMin, 0.001)
        assertEquals(30.0, s.remMin, 0.001)
        assertEquals(10.0, s.awakeMin, 0.001)
        assertEquals(180.0, s.asleepMin, 0.001)
        val days = HcMetrics.daily(HcMetrics.Metric.SLEEP, listOf(r), utc, LocalDate.parse("2026-12-15"), LocalDate.parse("2026-12-16"))
        assertNull(days[0].value)
        assertEquals(3.0, days[1].value!!, 0.001)
    }

    @Test
    fun sleepWithoutStagesUsesTheWholeSession() {
        val s = HcMetrics.sleep(row("2026-12-15T22:00:00Z", "2026-12-16T06:00:00Z", "{}"))
        assertEquals(480.0, s.asleepMin, 0.001)
        assertTrue(!s.hasStages)
    }

    @Test
    fun workoutUsesItsTitleOrFallsBack() {
        val titled = HcMetrics.workout("a", row("2026-12-16T13:43:00Z", "2026-12-16T14:07:00Z", """{"title":"Evening walk","exerciseType":79}"""))
        assertEquals("Evening walk", titled.title)
        val plain = HcMetrics.workout("b", row("2026-12-16T13:43:00Z", "2026-12-16T14:07:00Z", """{"exerciseType":79}"""))
        assertTrue(plain.title.isNotBlank())
    }

    @Test
    fun routeReadsPointsLengthAndClimb() {
        val json = """{"route":[
            {"time":"2026-12-16T13:43:00Z","latitude":26.1500,"longitude":85.9000,"altitude":50.0},
            {"time":"2026-12-16T13:44:00Z","latitude":26.1510,"longitude":85.9000,"altitude":53.0},
            {"time":"2026-12-16T13:45:00Z","latitude":26.1520,"longitude":85.9000,"altitude":52.5}]}"""
        val pts = HcMetrics.route(json)
        assertEquals(3, pts.size)
        // 0.002 degrees of latitude is about 222 m.
        assertEquals(222.0, HcMetrics.routeMeters(pts), 3.0)
        assertEquals(3.0, HcMetrics.routeClimb(pts), 0.01)
        assertNotNull(pts[0].altitude)
        assertTrue(HcMetrics.route("not json").isEmpty())
        assertTrue(HcMetrics.route("""{"route":[]}""").isEmpty())
    }

    @Test
    fun statsIgnoreEmptyDays() {
        val days = listOf(
            HcMetrics.DayValue(LocalDate.parse("2026-12-15"), null),
            HcMetrics.DayValue(LocalDate.parse("2026-12-16"), 10.0),
            HcMetrics.DayValue(LocalDate.parse("2026-12-17"), 30.0),
        )
        val s = HcMetrics.stats(days)!!
        assertEquals(20.0, s.average, 0.001)
        assertEquals(10.0, s.min, 0.001)
        assertEquals(30.0, s.max, 0.001)
        assertEquals(2, s.daysWithData)
        assertNull(HcMetrics.stats(listOf(HcMetrics.DayValue(LocalDate.parse("2026-12-15"), null))))
    }

    @Test
    fun textHelpers() {
        assertEquals("2h 05m", HcMetrics.duration(125.0))
        assertEquals("24m", HcMetrics.duration(24.0))
        assertEquals("1.75", HcMetrics.format(1.75, 2))
        assertEquals("7.1", HcMetrics.format(7.14, 1))
    }

    private fun stages(vararg parts: Triple<String, String, Int>): String =
        """{"stages":[""" + parts.joinToString(",") { """{"startTime":"${it.first}","endTime":"${it.second}","stage":${it.third}}""" } + "]}"

    private fun sleepRow(start: String, end: String, modified: Long, vararg parts: Triple<String, String, Int>) =
        HcMetrics.Row(ms(start), ms(end), JSONObject(stages(*parts)), modified)

    @Test
    fun theSameNightWrittenTwiceCountsOnce() {
        val night = arrayOf(
            Triple("2026-12-16T22:00:00Z", "2026-12-17T00:00:00Z", 4),
            Triple("2026-12-17T00:00:00Z", "2026-12-17T02:00:00Z", 5),
        )
        val a = sleepRow("2026-12-16T22:00:00Z", "2026-12-17T02:00:00Z", 1, *night)
        val b = sleepRow("2026-12-16T22:00:00Z", "2026-12-17T02:00:00Z", 2, *night)
        val list = HcMetrics.nights(listOf(a, b))
        assertEquals(1, list.size)
        assertEquals(240.0, list[0].asleepMin, 0.001)
        val d = HcMetrics.daily(HcMetrics.Metric.SLEEP, listOf(a, b), utc, LocalDate.parse("2026-12-17"), LocalDate.parse("2026-12-17"))[0]
        assertEquals(4.0, d.value!!, 0.001)
    }

    @Test
    fun theNewerRecordWinsWhereTheyDisagree() {
        val old = sleepRow("2026-12-16T22:00:00Z", "2026-12-17T00:00:00Z", 1, Triple("2026-12-16T22:00:00Z", "2026-12-17T00:00:00Z", 4))
        val newer = sleepRow("2026-12-16T22:00:00Z", "2026-12-17T00:00:00Z", 2, Triple("2026-12-16T22:00:00Z", "2026-12-17T00:00:00Z", 5))
        val n = HcMetrics.nights(listOf(old, newer))[0]
        assertEquals(120.0, n.deepMin, 0.001)
        assertEquals(0.0, n.lightMin, 0.001)
    }

    @Test
    fun aNightSplitIntoTwoSessionsJoinsUp() {
        val first = sleepRow("2026-12-16T22:00:00Z", "2026-12-17T00:00:00Z", 1, Triple("2026-12-16T22:00:00Z", "2026-12-17T00:00:00Z", 4))
        val second = sleepRow("2026-12-17T00:10:00Z", "2026-12-17T02:00:00Z", 1, Triple("2026-12-17T00:10:00Z", "2026-12-17T02:00:00Z", 5))
        val list = HcMetrics.nights(listOf(first, second))
        assertEquals(1, list.size)
        assertEquals(ms("2026-12-16T22:00:00Z"), list[0].startMs)
        assertEquals(ms("2026-12-17T02:00:00Z"), list[0].endMs)
        assertEquals(230.0, list[0].asleepMin, 0.001)
    }

    @Test
    fun aNapIsItsOwnNight() {
        val night = sleepRow("2026-12-16T22:00:00Z", "2026-12-17T06:00:00Z", 1)
        val nap = sleepRow("2026-12-17T13:00:00Z", "2026-12-17T13:40:00Z", 1)
        val list = HcMetrics.nights(listOf(night, nap))
        assertEquals(2, list.size)
        assertEquals(480.0, list[0].asleepMin, 0.001)
        assertEquals(40.0, list[1].asleepMin, 0.001)
    }

    @Test
    fun wakeUpsCountOnlyInTheMiddle() {
        val r = sleepRow(
            "2026-12-16T22:00:00Z", "2026-12-17T02:00:00Z", 1,
            Triple("2026-12-16T22:00:00Z", "2026-12-16T22:10:00Z", 1),
            Triple("2026-12-16T22:10:00Z", "2026-12-17T00:00:00Z", 4),
            Triple("2026-12-17T00:00:00Z", "2026-12-17T00:05:00Z", 1),
            Triple("2026-12-17T00:05:00Z", "2026-12-17T01:00:00Z", 5),
            Triple("2026-12-17T01:00:00Z", "2026-12-17T01:03:00Z", 1),
            Triple("2026-12-17T01:03:00Z", "2026-12-17T01:50:00Z", 6),
            Triple("2026-12-17T01:50:00Z", "2026-12-17T02:00:00Z", 1),
        )
        val n = HcMetrics.nights(listOf(r))[0]
        assertEquals(2, n.wakeCount)
        assertEquals(4, n.segments.map { it.stage }.distinct().size)
        assertTrue(n.hasStages)
    }
}
