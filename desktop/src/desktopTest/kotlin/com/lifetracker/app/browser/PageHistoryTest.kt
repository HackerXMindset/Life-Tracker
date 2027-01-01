package com.lifetracker.app.browser

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.lifetracker.app.timeline.DayEdit
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PageHistoryTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val day = LocalDate.of(2026, 12, 20)
    private fun at(date: LocalDate, hour: Int) = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    private fun history(dir: File, vararg times: Long): File {
        val f = File(dir, "History")
        val c = BundledSQLiteDriver().open(f.absolutePath)
        fun run(sql: String) = c.prepare(sql).use { it.step() }
        run("CREATE TABLE urls(id INTEGER PRIMARY KEY, url TEXT, title TEXT)")
        run("CREATE TABLE visits(id INTEGER PRIMARY KEY, url INTEGER, visit_time INTEGER, visit_duration INTEGER)")
        run("INSERT INTO urls VALUES (1, 'https://example.com/a', 'Example')")
        times.forEachIndexed { i, t -> run("INSERT INTO visits VALUES (${i + 1}, 1, ${BraveHistory.msToChromeTime(t)}, 0)") }
        c.close()
        return f
    }

    @Test
    fun onlyTheChosenDayIsRead() {
        val dir = Files.createTempDirectory("kairos-pages").toFile()
        val file = history(dir, at(day.minusDays(1), 23), at(day, 9), at(day, 10), at(day.plusDays(1), 0))
        val pages = PageHistory.forDay(day, zone, listOf(file))
        assertTrue(pages.browsersFound)
        assertEquals(listOf(at(day, 9), at(day, 10)), pages.visits.map { it.timeMs })

        val hide = DayEdit(id = 1, kind = DayEdit.Kind.Hide, startMs = at(day, 9), endMs = at(day, 10))
        assertEquals(listOf(at(day, 10)), PageHistory.visible(pages.visits, listOf(hide)).map { it.timeMs })
        dir.deleteRecursively()
    }

    @Test
    fun noHistoryFileIsSaidApartFromAnEmptyDay() {
        assertFalse(PageHistory.forDay(day, zone, emptyList()).browsersFound)
    }
}
