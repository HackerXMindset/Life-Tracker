package com.lifetracker.app.data

import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepScheduleTest {
    private val zone = ZoneOffset.UTC

    private fun night(day: Int, bedH: Int, bedM: Int, wakeH: Int, wakeM: Int, source: String = SleepStats.HEALTH_CONNECT): SleepNightEntity {
        val wake = LocalDate.of(2026, 12, day).atStartOfDay(zone).plusHours(wakeH.toLong()).plusMinutes(wakeM.toLong())
        val bedDay = if (bedH * 60 + bedM > wakeH * 60 + wakeM) wake.toLocalDate().minusDays(1) else wake.toLocalDate()
        val bed = bedDay.atStartOfDay(zone).plusHours(bedH.toLong()).plusMinutes(bedM.toLong())
        return SleepNightEntity(wake.toLocalDate().toString(), bed.toInstant().toEpochMilli(), wake.toInstant().toEpochMilli(), source)
    }

    @Test
    fun tooFewNightsGiveNothing() {
        assertNull(SleepSchedule.of((1..4).map { night(it, 23, 0, 7, 0) }, zone))
    }

    @Test
    fun aRegularNightIsFoundExactly() {
        val s = SleepSchedule.of((1..7).map { night(it, 23, 30, 7, 15) }, zone)!!
        assertEquals("23:30", SleepSchedule.clock(s.bedMinute))
        assertEquals("07:15", SleepSchedule.clock(s.wakeMinute))
        assertEquals(0, s.bedSpreadMin)
    }

    @Test
    fun bedtimesAcrossMidnightAverageOnTheCircle() {
        // 23:40 and 00:20 are forty minutes apart; the usual time is midnight, not noon.
        val s = SleepSchedule.of(
            listOf(night(1, 23, 40, 7, 0), night(2, 0, 20, 7, 0), night(3, 23, 40, 7, 0), night(4, 0, 20, 7, 0), night(5, 23, 40, 7, 0), night(6, 0, 20, 7, 0)),
            zone,
        )!!
        assertTrue(SleepSchedule.clock(s.bedMinute), s.bedMinute == 0 || s.bedMinute in 1435..1439 || s.bedMinute in 0..5)
        assertTrue(s.bedSpreadMin in 18..22)
    }

    @Test
    fun skippedNightsAreIgnored() {
        val list = (1..4).map { night(it, 23, 0, 7, 0) } + night(5, 3, 0, 11, 0, SleepStats.SKIPPED)
        assertNull(SleepSchedule.of(list, zone))
    }

    @Test
    fun theTextSaysHowRegular() {
        val s = SleepSchedule.of((1..7).map { night(it, 23, 30, 7, 15) }, zone)!!
        assertTrue(SleepSchedule.text(s).contains("Very regular"))
        assertTrue(SleepSchedule.text(s).contains("23:30"))
    }
}
