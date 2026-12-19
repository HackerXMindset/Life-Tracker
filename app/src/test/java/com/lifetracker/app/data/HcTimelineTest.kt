package com.lifetracker.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HcTimelineTest {
    private fun min(m: Int) = m * 60_000L
    private val base = 1_760_000_000_000L

    private fun trip(id: String, startMin: Int, endMin: Int, mode: String = "walk", source: String = "guess", median: Int = 4, distance: Int = 1000) =
        TripEntity(id, base + min(startMin), base + min(endMin), "p1", "p2", distance, median, 6, "WALKING=1", mode, source)

    private fun workout(id: String, type: Int, startMin: Int, endMin: Int, metres: Double? = 1750.0) =
        HcTimeline.Workout(id, "Evening walk", type, base + min(startMin), base + min(endMin), metres, 109, 128, true)

    @Test
    fun aBandWalkTheSamePhoneTripTakesTheBandsNumbers() {
        val out = HcTimeline.overlay(listOf(trip("t1", 0, 26, distance = 1500)), listOf(workout("w1", 79, 2, 25, 1750.0)))
        assertEquals(1, out.trips.size)
        assertEquals(1750, out.trips[0].distanceM)
        assertEquals("walk", out.trips[0].mode)
        assertTrue(out.shown.isEmpty())
        // 1.75 km in 23 minutes is about 4.6 km/h.
        assertEquals(5, out.trips[0].medianKmh)
    }

    @Test
    fun aWalkWithNoPhoneTripIsShownByItself() {
        val out = HcTimeline.overlay(listOf(trip("t1", 300, 330)), listOf(workout("w1", 79, 0, 24)))
        assertEquals(1, out.shown.size)
        assertEquals(1000, out.trips[0].distanceM)
    }

    @Test
    fun aGymWorkoutIsNeverFoldedIntoATrip() {
        val out = HcTimeline.overlay(listOf(trip("t1", 0, 30)), listOf(workout("w1", 70, 0, 30)))
        assertEquals(1, out.shown.size)
        assertEquals(1000, out.trips[0].distanceM)
    }

    @Test
    fun aFastVehicleTripIsNotTheSameAsABandWalk() {
        val train = trip("t1", 0, 30, mode = "train", median = 60, distance = 25000)
        val out = HcTimeline.overlay(listOf(train), listOf(workout("w1", 79, 5, 20)))
        assertEquals(25000, out.trips[0].distanceM)
        assertEquals(1, out.shown.size)
    }

    @Test
    fun aModeYouSetYourselfIsKept() {
        val mine = trip("t1", 0, 26, mode = "cycle", source = "you")
        val out = HcTimeline.overlay(listOf(mine), listOf(workout("w1", 79, 0, 26)))
        assertEquals("cycle", out.trips[0].mode)
    }

    @Test
    fun aBriefTouchIsNotTheSameJourney() {
        val out = HcTimeline.overlay(listOf(trip("t1", 0, 60)), listOf(workout("w1", 79, 58, 90)))
        assertEquals(1, out.shown.size)
    }

    @Test
    fun workoutTypesThatAreWaysOfGettingAbout() {
        assertEquals("walk", HcTimeline.travelMode(79))
        assertEquals("run", HcTimeline.travelMode(56))
        assertEquals("cycle", HcTimeline.travelMode(8))
        assertNull(HcTimeline.travelMode(70))
    }

    @Test
    fun sleepMinutesUseTheBandsAsleepTimeWhenKnown() {
        val inBed = SleepNightEntity("2026-12-17", base, base + min(596), SleepStats.HEALTH_CONNECT)
        assertEquals(596, SleepStats.minutes(inBed))
        val asleep = inBed.copy(asleepMin = 547, detail = "deep 2h 40m")
        assertEquals(547, SleepStats.minutes(asleep))
        assertEquals(0, SleepStats.minutes(asleep.copy(source = SleepStats.SKIPPED)))
    }

    @Test
    fun nightDetailReadsWell() {
        val seg = { start: Int, end: Int, stage: Int ->
            """{"startTime":"2026-12-16T${"%02d".format(start / 60)}:${"%02d".format(start % 60)}:00Z","endTime":"2026-12-16T${"%02d".format(end / 60)}:${"%02d".format(end % 60)}:00Z","stage":$stage}"""
        }
        val json = """{"stages":[${seg(60, 120, 5)},${seg(120, 125, 1)},${seg(125, 200, 4)},${seg(200, 260, 6)}]}"""
        val r = HcMetrics.Row(
            java.time.Instant.parse("2026-12-16T01:00:00Z").toEpochMilli(), java.time.Instant.parse("2026-12-16T04:20:00Z").toEpochMilli(),
            org.json.JSONObject(json),
        )
        val n = HcMetrics.nights(listOf(r))[0]
        assertEquals("deep 1h 00m, light 1h 15m, REM 1h 00m, woke once", HcMetrics.nightDetail(n))
    }

    private fun sleepRow(startMin: Int, endMin: Int) =
        HcMetrics.Row(base + min(startMin), base + min(endMin), org.json.JSONObject(), 0L)

    @Test
    fun aShortSleepInTheAfternoonIsANap() {
        val night = sleepRow(-600, -120) // 8 hours, ended two hours before the nap
        val nap = sleepRow(100, 160) // an hour at 14:00-ish, well clear of the night
        val nights = HcMetrics.nights(listOf(night, nap))
        val out = HcTimeline.naps(nights, base - min(24 * 60), base + min(24 * 60))
        assertEquals(1, out.size)
        assertEquals(60, out[0].asleepMin)
    }

    @Test
    fun theTailOfARealNightIsNotANap() {
        val night = sleepRow(-600, -120)
        val tail = sleepRow(-30, 20) // woke for an hour and a half, then slept again: within two hours of the night
        val out = HcTimeline.naps(HcMetrics.nights(listOf(night, tail)), base - min(24 * 60), base + min(24 * 60))
        assertTrue(out.isEmpty())
    }

    @Test
    fun aTenMinuteDozeIsNotANap() {
        val out = HcTimeline.naps(HcMetrics.nights(listOf(sleepRow(300, 310))), base, base + min(24 * 60))
        assertTrue(out.isEmpty())
    }

    @Test
    fun onlyNapsThatBeganOnTheDayAreListed() {
        val nights = HcMetrics.nights(listOf(sleepRow(100, 160), sleepRow(2000, 2060)))
        val out = HcTimeline.naps(nights, base, base + min(24 * 60))
        assertEquals(1, out.size)
    }
}
