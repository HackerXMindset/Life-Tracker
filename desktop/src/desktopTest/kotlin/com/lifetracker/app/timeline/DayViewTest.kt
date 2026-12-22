package com.lifetracker.app.timeline

import com.lifetracker.app.data.ProgramBlockEntity
import com.lifetracker.app.data.SiteVisitEntity
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DayViewTest {
    private fun block(start: Long, end: Long, process: String, title: String? = null) =
        ProgramBlockEntity(startMs = start, endMs = end, process = process, title = title)

    private fun visit(start: Long, end: Long, site: String, title: String? = null) =
        SiteVisitEntity(startMs = start, endMs = end, site = site, page = null, title = title, isPrivate = false, audibleMs = 0)

    private fun day(blocks: List<ProgramBlockEntity>, visits: List<SiteVisitEntity> = emptyList()) = DayView.segments(blocks, visits, 0, 1000)

    private fun shape(segments: List<Segment>) = segments.map { Triple(it.startMs, it.endMs, it.name) }

    @Test
    fun aProgramIsNamedWithoutExe() {
        assertEquals("Code", DayView.programName("Code.EXE"))
        assertEquals("python", DayView.programName("python"))
    }

    @Test
    fun aSiteRenamesOnlyItsPartOfTheBrowserBlock() {
        val s = day(listOf(block(100, 500, "brave.exe")), listOf(visit(200, 300, "github.com")))
        assertEquals(listOf(Triple(100L, 200L, "brave"), Triple(200L, 300L, "github.com"), Triple(300L, 500L, "brave")), shape(s))
    }

    @Test
    fun aVisitNeverAddsTimeOutsideTheBrowser() {
        // The extension keeps reporting while another program is in front: that time stays the other program's.
        val s = day(listOf(block(0, 100, "brave.exe"), block(100, 300, "Code.exe")), listOf(visit(50, 400, "youtube.com")))
        assertEquals(listOf(Triple(0L, 50L, "brave"), Triple(50L, 100L, "youtube.com"), Triple(100L, 300L, "Code")), shape(s))
        assertEquals(300, DayView.totalMs(s))
    }

    @Test
    fun visitsWithNoBrowserBlockShowNothing() = assertTrue(day(emptyList(), listOf(visit(0, 100, "a.com"))).isEmpty())

    @Test
    fun oneVisitCanSpanTwoBrowserBlocks() {
        val s = day(listOf(block(0, 100, "brave.exe"), block(150, 250, "brave.exe")), listOf(visit(0, 250, "a.com")))
        assertEquals(listOf(Triple(0L, 100L, "a.com"), Triple(150L, 250L, "a.com")), shape(s))
    }

    @Test
    fun overlappingVisitsDoNotCountTwice() {
        val s = day(listOf(block(0, 100, "chrome.exe")), listOf(visit(0, 60, "a.com"), visit(40, 100, "b.com")))
        assertEquals(listOf(Triple(0L, 60L, "a.com"), Triple(60L, 100L, "b.com")), shape(s))
    }

    @Test
    fun touchingPiecesOfTheSameThingAreJoined() {
        val s = day(
            listOf(block(0, 100, "msedge.exe"), block(100, 200, "MSEDGE.EXE")),
            listOf(visit(0, 80, "a.com"), visit(80, 200, "a.com")),
        )
        assertEquals(listOf(Triple(0L, 200L, "a.com")), shape(s))
    }

    @Test
    fun theDayCutsWhatRunsOverMidnight() {
        val s = DayView.segments(listOf(block(-50, 80, "Code.exe"), block(900, 1200, "Code.exe")), emptyList(), 0, 1000)
        assertEquals(listOf(Triple(0L, 80L, "Code"), Triple(900L, 1000L, "Code")), shape(s))
    }

    @Test
    fun overlappingBlocksDoNotCountTwice() {
        val s = day(listOf(block(0, 100, "a.exe"), block(60, 160, "b.exe"), block(70, 90, "c.exe")))
        assertEquals(listOf(Triple(0L, 100L, "a"), Triple(100L, 160L, "b")), shape(s))
    }

    @Test
    fun theSiteTitleWinsAndTheBlockTitleFillsIn() {
        val s = day(listOf(block(0, 100, "brave.exe", "window title")), listOf(visit(0, 50, "a.com", "page title"), visit(50, 100, "b.com")))
        assertEquals("page title", s[0].title)
        assertEquals("window title", s[1].title)
        assertNull(day(listOf(block(0, 10, "x.exe")))[0].title)
    }

    @Test
    fun totalsByProgramAndBySite() {
        val s = day(
            listOf(block(0, 300, "brave.exe"), block(300, 400, "Code.exe"), block(400, 500, "code.exe")),
            listOf(visit(0, 100, "b.com"), visit(100, 250, "a.com")),
        )
        assertEquals(listOf(Total("brave", 300), Total("Code", 200)), DayView.programTotals(s))
        assertEquals(listOf(Total("a.com", 150), Total("b.com", 100)), DayView.siteTotals(s))
    }

    @Test
    fun aDayIsTheLocalOne() {
        val kolkata = ZoneId.of("Asia/Kolkata")
        val r = DayView.dayRange(LocalDate.of(2026, 12, 22), kolkata)
        assertEquals(LocalDate.of(2026, 12, 22).atStartOfDay(kolkata).toInstant().toEpochMilli(), r.first)
        assertEquals(24 * 3600 * 1000L, r.last - r.first + 1)
        // A day when clocks go forward is an hour shorter.
        val spring = DayView.dayRange(LocalDate.of(2026, 3, 29), ZoneId.of("Europe/London"))
        assertEquals(23 * 3600 * 1000L, spring.last - spring.first + 1)
    }
}
