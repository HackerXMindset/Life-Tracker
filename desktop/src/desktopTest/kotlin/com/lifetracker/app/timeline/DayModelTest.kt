package com.lifetracker.app.timeline

import com.lifetracker.app.data.ActivityDatabase
import com.lifetracker.app.data.ActivityDb
import com.lifetracker.app.data.ProgramBlockEntity
import com.lifetracker.app.data.SiteVisitEntity
import com.lifetracker.app.tracking.Block
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking

class DayModelTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val date = LocalDate.of(2026, 12, 22) // a Tuesday
    private val start = DayView.dayRange(date, zone).first

    @Test
    fun theTitleSaysTodayAndYesterday() {
        assertEquals("Today", DayModel.title(date, date))
        assertEquals("Yesterday", DayModel.title(date.minusDays(1), date))
        assertEquals("Sun 20 Dec", DayModel.title(date.minusDays(2), date))
        assertEquals("Tuesday, 22 December 2026", DayModel.subtitle(date))
    }

    @Test
    fun theClockIsLocal() = assertEquals("09:05", DayModel.clock(start + (9 * 60 + 5) * 60_000L, zone))

    @Test
    fun theWeekRunsMondayToSunday() {
        val week = DayModel.weekOf(date)
        assertEquals(LocalDate.of(2026, 12, 21), week.first())
        assertEquals(LocalDate.of(2026, 12, 27), week.last())
        assertEquals(7, week.size)
        assertEquals(week, DayModel.weekOf(week.last()))
    }

    @Test
    fun movingNeverGoesIntoTheFuture() {
        assertEquals(date.minusDays(7), DayModel.move(date, date, days = -7))
        assertEquals(date, DayModel.move(date, date, days = 1))
        assertEquals(date, DayModel.move(date.minusDays(3), date, days = 7))
        assertEquals(LocalDate.of(2026, 11, 22), DayModel.move(date, date, months = -1))
        assertEquals(LocalDate.of(2026, 2, 28), DayModel.move(LocalDate.of(2026, 3, 31), date, months = -1))
    }

    @Test
    fun findingWhatWasInFrontAtAMoment() {
        val s = listOf(Segment(10, 20, "a.exe", null, null), Segment(30, 40, "b.exe", null, null))
        assertEquals("a", DayModel.segmentAt(s, 10)?.name)
        assertNull(DayModel.segmentAt(s, 20))
        assertEquals("b", DayModel.segmentAt(s, 39)?.name)
    }

    @Test
    fun thePlaceOnTheStripRunsFromZeroToOne() {
        val day = DayView.dayRange(date, zone)
        assertEquals(0f, DayModel.fraction(day.first, day))
        assertEquals(0.5f, DayModel.fraction(day.first + 12 * 3_600_000L, day))
        assertEquals(1f, DayModel.fraction(day.last + 10_000, day))
    }

    private fun db(body: suspend (ActivityDatabase, DayLoader) -> Unit) {
        val file = File.createTempFile("day", ".db")
        val db = ActivityDb.open(file)
        try {
            runBlocking { body(db, DayLoader(db.activityDao(), zone)) }
        } finally {
            db.close()
            file.delete()
        }
    }

    private fun block(from: Long, to: Long, process: String) = ProgramBlockEntity(startMs = from, endMs = to, process = process, title = null)

    @Test
    fun theLoaderReadsOneDayAndCutsAtMidnight() = db { db, loader ->
        val dao = db.activityDao()
        dao.insertBlock(block(start - 60_000, start + 60_000, "late.exe"))
        dao.insertBlock(block(start - 7_200_000, start - 3_600_000, "yesterday.exe"))
        val s = loader.load(date, null)
        assertEquals(listOf("late"), s.map { it.name })
        assertEquals(60_000L, s[0].durationMs)
    }

    @Test
    fun theOpenBlockIsAddedWithoutCountingItsSavedPartTwice() = db { db, loader ->
        db.activityDao().insertBlock(block(start + 1_000, start + 61_000, "a.exe"))
        val s = loader.load(date, Block(start + 1_000, start + 200_000, "a.exe", null))
        assertEquals(1, s.size)
        assertEquals(199_000L, s[0].durationMs)
    }

    @Test
    fun theOpenBlockOfAnotherDayIsLeftOut() = db { _, loader ->
        assertEquals(emptyList(), loader.load(date.minusDays(1), Block(start + 1_000, start + 2_000, "a.exe", null)))
    }

    @Test
    fun websitesShowInsideTheBrowser() = db { db, loader ->
        val dao = db.activityDao()
        dao.insertBlock(block(start, start + 100_000, "brave.exe"))
        dao.insertVisit(SiteVisitEntity(startMs = start, endMs = start + 100_000, site = "a.com", page = null, title = null, isPrivate = false, audibleMs = 0))
        assertEquals(listOf("a.com"), loader.load(date, null).map { it.name })
    }
}
