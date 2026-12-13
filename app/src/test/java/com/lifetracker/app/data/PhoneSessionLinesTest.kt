package com.lifetracker.app.data

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The exact, in-order list of what was used in a phone period. */
class PhoneSessionLinesTest {
    private val zone = ZoneId.of("Asia/Calcutta")
    private fun at(h: Int, m: Int, s: Int, day: Int = 13): Long = LocalDateTime.of(2026, 12, day, h, m, s).atZone(zone).toInstant().toEpochMilli()

    private fun block(vararg stretches: Triple<String, Long, Long>): UsageDays.Block {
        val apps = stretches.map { it.first }.distinct().map { UsageDays.AppUse(it, it.uppercase(), "", 0L, 1) }
        return UsageDays.Block(
            pkg = stretches.first().first, label = "x", activityId = "",
            startMs = stretches.minOf { it.second }, endMs = stretches.maxOf { it.third }, activeMs = 0L,
            apps = apps, appSpans = stretches.groupBy({ it.first }, { it.second to it.third }),
        )
    }

    @Test
    fun everyStretchIsOneLineInTheOrderItHappenedWithSeconds() {
        val b = block(
            Triple("yt", at(18, 31, 12), at(18, 34, 40)),
            Triple("tg", at(18, 34, 41), at(18, 36, 2)),
            Triple("yt", at(18, 40, 0), at(18, 40, 45)),
        )
        assertEquals(
            listOf(
                "6:31:12–6:34:40 pm · YT · 3 min 28 s",
                "6:34:41–6:36:02 pm · TG · 1 min 21 s",
                "6:40:00–6:40:45 pm · YT · 45 s",
            ),
            PhoneSessionLines.lines(b, zone, withNames = true),
        )
    }

    @Test
    fun oneAppNeedsNoName() {
        val b = block(Triple("yt", at(9, 5, 0), at(9, 5, 30)))
        assertEquals(listOf("9:05:00–9:05:30 am · 30 s"), PhoneSessionLines.lines(b, zone, withNames = false))
    }

    @Test
    fun timesAcrossNoonAndMidnightKeepBothMarks() {
        assertEquals("11:59:58 am–12:03:10 pm", PhoneSessionLines.range(at(11, 59, 58), at(12, 3, 10), zone))
        assertEquals("11:58:00 pm–12:02:00 am", PhoneSessionLines.range(at(23, 58, 0), at(0, 2, 0, day = 14), zone))
        assertEquals("12:00:05–12:10:00 am", PhoneSessionLines.range(at(0, 0, 5), at(0, 10, 0), zone))
    }

    @Test
    fun lengthsAreToTheSecond() {
        assertEquals("0 s", PhoneSessionLines.length(400))
        assertEquals("59 s", PhoneSessionLines.length(59_999))
        assertEquals("1 min 00 s", PhoneSessionLines.length(60_000))
        assertEquals("1 h 02 min 09 s", PhoneSessionLines.length((3600 + 120 + 9) * 1000L))
    }

    @Test
    fun aLongListIsCutOnTheRowButNotOnTheEditPage() {
        val many = (0 until 130).map { Triple("yt", at(10, 0, 0) + it * 10_000L, at(10, 0, 5) + it * 10_000L) }.toTypedArray()
        val b = block(*many)
        val row = PhoneSessionLines.lines(b, zone, withNames = false)
        assertEquals(PhoneSessionLines.ROW_LIMIT + 1, row.size)
        assertTrue(row.last().startsWith("… and 10 more"))
        assertEquals(130, PhoneSessionLines.lines(b, zone, withNames = false, limit = Int.MAX_VALUE).size)
    }
}
