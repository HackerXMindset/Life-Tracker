package com.lifetracker.app.data

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneDaysTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val date = LocalDate.of(2026, 12, 30)
    private val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
    private fun at(hour: Int, minute: Int = 0) = start + (hour * 60 + minute) * 60_000L

    private val visit = PlaceVisitEntity("v1", "home", start - 3_600_000L, at(8), 0.0, 0.0, "gps", false, false)
    private val app = UsageDays.Block("com.example.reader", "Reader", "", at(9), at(9, 30), 20 * 60_000L)
    private val glance = UsageDays.Block("com.example.clock", "Clock", "", at(10), at(10, 1), 30_000L)
    private val call = CallEntity("c1", "123", "Sam", CallStats.OUTGOING, at(11), 600)
    private val records = PhoneDays.Records(
        blocks = listOf(app, glance),
        usageMs = 21 * 60_000L,
        visits = listOf(visit),
        placeNames = mapOf("home" to "Home"),
        calls = listOf(call),
        steps = 4321,
    )

    private fun build(r: PhoneDays.Records = records, show: PhoneDays.Show = PhoneDays.Show()) =
        PhoneDays.build(date, zone, r, show, at(23))

    @Test
    fun theDayHoldsWhatTheTimelineShows() {
        val day = build()
        assertEquals("2026-12-30", day.date)
        assertEquals(4321, day.steps)
        assertEquals(21, day.phoneMinutes)
        assertEquals(listOf("Home", "Reader", "Clock", "Call with Sam"), day.rows.map { it.title })
        // A stay that began the evening before starts at midnight.
        assertEquals(start, day.rows.first().startMs)
        assertEquals("20 min on screen", day.rows[1].detail)
    }

    @Test
    fun whatYouHidOrMovedIsSentAsYouLeftIt() {
        val hidden = TimelineEdits.edit(TimelineEdits.CALL, "c1", hidden = true, now = 1)
        val moved = TimelineEdits.edit(TimelineEdits.VISIT, "v1", startMs = at(6), endMs = at(7), now = 1)
        val day = build(
            PhoneDays.Records(
                visits = listOf(visit), placeNames = mapOf("home" to "Home"), calls = listOf(call),
                edits = listOf(hidden, moved).associateBy { it.key },
            ),
        )
        assertEquals(listOf("Home"), day.rows.map { it.title })
        assertEquals(at(6), day.rows.single().startMs)
        assertEquals(at(7), day.rows.single().endMs)
    }

    @Test
    fun whatIsKeptOffTheTimelineIsNotSent() {
        val day = build(show = PhoneDays.Show(calls = false, places = false, health = false, minBlockMs = 60_000L))
        assertEquals(listOf("Reader"), day.rows.map { it.title })
        assertEquals(0, day.steps)
        val none = build(show = PhoneDays.Show(usage = false, calls = false, places = false, health = false))
        assertEquals(true, none.isEmpty)
    }

    @Test
    fun theFileCarriesTheDaysToThePc() {
        val text = PhoneDayFile.write(listOf(build()), "abcd1234")
        val parsed = PhoneDayFile.parse(text)!!
        assertEquals("abcd1234", parsed.device)
        assertEquals(listOf(build()), parsed.days)
        assertNull(PhoneDayFile.parse("""{"app":"kairos-rows","format":1}"""))
        assertEquals("abcd1234", PhoneDayFile.deviceOf(PhoneDayFile.fileName("2026-12-30_10-00-00-000", "abcd1234")))
        assertNull(RowSync.deviceOf(PhoneDayFile.fileName("2026-12-30_10-00-00-000", "abcd1234")))
    }
}
