package com.lifetracker.app.browser

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BraveHistoryTest {
    private val day = 1_750_000_000_000L // some moment in 2025

    private fun makeHistory(dir: File): File {
        val f = File(dir, "History")
        val c = BundledSQLiteDriver().open(f.absolutePath)
        fun run(sql: String) = c.prepare(sql).use { it.step() }
        run("CREATE TABLE urls(id INTEGER PRIMARY KEY, url TEXT, title TEXT, visit_count INTEGER, last_visit_time INTEGER)")
        run("CREATE TABLE visits(id INTEGER PRIMARY KEY, url INTEGER, visit_time INTEGER, visit_duration INTEGER)")
        run("INSERT INTO urls VALUES (1, 'https://www.example.com/a/b?q=secret#top', 'Example', 2, 0)")
        run("INSERT INTO urls VALUES (2, 'brave://settings/', 'Settings', 1, 0)")
        run("INSERT INTO urls VALUES (3, 'https://news.site/x', NULL, 1, 0)")
        run("INSERT INTO visits VALUES (1, 1, ${BraveHistory.msToChromeTime(day + 5_000)}, 12000000)")
        run("INSERT INTO visits VALUES (2, 2, ${BraveHistory.msToChromeTime(day + 6_000)}, 0)")
        run("INSERT INTO visits VALUES (3, 3, ${BraveHistory.msToChromeTime(day + 9_000)}, 0)")
        run("INSERT INTO visits VALUES (4, 1, ${BraveHistory.msToChromeTime(day - 100_000)}, 0)")
        c.close()
        return f
    }

    @Test
    fun timeConvertsBothWays() {
        assertEquals(day, BraveHistory.chromeTimeToMs(BraveHistory.msToChromeTime(day)))
        // 1970-01-01 in Chromium time
        assertEquals(11_644_473_600_000_000L, BraveHistory.msToChromeTime(0))
    }

    @Test
    fun readsOnlyWebVisitsSinceTheGivenTimeOldestFirst() {
        val dir = Files.createTempDirectory("kairos-hist").toFile()
        val visits = BraveHistory.readVisits(makeHistory(dir), sinceMs = day)
        assertEquals(2, visits.size)
        assertEquals("www.example.com", visits[0].site)
        assertEquals(day + 5_000, visits[0].timeMs)
        assertEquals(12_000L, visits[0].durationMs)
        assertEquals("news.site", visits[1].site)
        assertEquals("", visits[1].title)
        dir.deleteRecursively()
    }

    @Test
    fun theAddressKeepsNoQueryOrHash() {
        val dir = Files.createTempDirectory("kairos-hist").toFile()
        val v = BraveHistory.readVisits(makeHistory(dir), sinceMs = day).first()
        assertEquals("https://www.example.com/a/b", v.page)
        assertTrue("secret" !in v.page)
        dir.deleteRecursively()
    }

    @Test
    fun theOriginalFileIsLeftAlone() {
        val dir = Files.createTempDirectory("kairos-hist").toFile()
        val f = makeHistory(dir)
        val before = f.readBytes()
        BraveHistory.readVisits(f, sinceMs = 0)
        assertTrue(before.contentEquals(f.readBytes()))
        dir.deleteRecursively()
    }

    @Test
    fun aMissingOrBrokenFileGivesAnEmptyList() {
        val dir = Files.createTempDirectory("kairos-hist").toFile()
        assertTrue(BraveHistory.readVisits(File(dir, "nope"), 0).isEmpty())
        val bad = File(dir, "History").apply { writeText("this is not a database") }
        assertTrue(BraveHistory.readVisits(bad, 0).isEmpty())
        val other = File(dir, "Other")
        val c = BundledSQLiteDriver().open(other.absolutePath)
        c.prepare("CREATE TABLE something(a)").use { it.step() }
        c.close()
        assertTrue(BraveHistory.readVisits(other, 0).isEmpty())
        dir.deleteRecursively()
    }

    @Test
    fun addressParsing() {
        assertEquals("a.com" to "https://a.com/x", BraveHistory.parseAddress("https://A.com/x?y=1"))
        assertEquals("localhost" to "http://localhost:3000/", BraveHistory.parseAddress("http://localhost:3000/#z"))
        assertNull(BraveHistory.parseAddress("brave://settings"))
        assertNull(BraveHistory.parseAddress("file:///c:/a.txt"))
        assertNull(BraveHistory.parseAddress("not an address"))
    }

    @Test
    fun findsHistoryFilesOfInstalledBrowsers() {
        val root = Files.createTempDirectory("kairos-local").toFile()
        val brave = File(root, "BraveSoftware/Brave-Browser/User Data/Default").apply { mkdirs() }
        File(brave, "History").writeText("x")
        File(root, "BraveSoftware/Brave-Browser/User Data/Profile 1").mkdirs() // no History file inside
        File(root, "Google/Chrome/User Data/Default").mkdirs()
        val found = BraveHistory.findHistoryFiles(root.absolutePath)
        assertEquals(1, found.size)
        assertTrue(found[0].path.contains("Brave-Browser"))
        assertTrue(BraveHistory.findHistoryFiles(null).isEmpty())
        root.deleteRecursively()
    }
}
