package com.lifetracker.app.tracking

import com.lifetracker.app.data.ActivityDatabase
import com.lifetracker.app.data.ActivityDb
import com.lifetracker.app.data.SiteVisitEntity
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class TrackerServiceTest {
    private class Fake : WindowReader {
        var reading = Reading("Code.exe", "main.kt", 0, false)
        var reads = 0
        override fun read(): Reading { reads++; return reading }
    }

    private class Rig(settings: TrackerService.Settings = TrackerService.Settings()) {
        val file: File = File.createTempFile("activity", ".db")
        val db: ActivityDatabase = ActivityDb.open(file)
        val fake = Fake()
        var now = 1_000_000L
        val service = TrackerService(fake, db.activityDao(), clock = { now }, sampleMs = 2_000, checkpointMs = 60_000, initial = settings)
        suspend fun run(seconds: Int) {
            repeat(seconds / 2) { service.tick(); now += 2_000 }
        }
        suspend fun saved() = db.activityDao().blocksBetween(0, Long.MAX_VALUE)
        fun close() { db.close(); file.delete() }
    }

    private fun rig(settings: TrackerService.Settings = TrackerService.Settings(), body: suspend Rig.() -> Unit) {
        val r = Rig(settings)
        try { runBlocking { r.body() } } finally { r.close() }
    }

    @Test
    fun aBlockIsSavedWhenTheProgramChangesForGood() = rig {
        run(20)
        fake.reading = Reading("chrome.exe", "Tab", 0, false)
        run(30)
        val rows = saved()
        assertEquals(1, rows.size)
        assertEquals("Code.exe", rows[0].process)
        assertEquals("main.kt", rows[0].title)
        assertTrue(rows[0].endMs > rows[0].startMs)
    }

    @Test
    fun aPlayingBrowserKeepsCountingWithNoInput() = rig {
        service.playing = { true }
        fake.reading = Reading("brave.exe", "A film", 600_000, false)
        run(20)
        assertNotNull(service.state.value.now)
    }

    @Test
    fun soundOnlyHelpsABrowserAndOnlyWhenSwitchedOn() = rig {
        service.playing = { true }
        fake.reading = Reading("Code.exe", "main.kt", 600_000, false)
        run(20)
        assertNull(service.state.value.now)
        service.apply(TrackerService.Settings(countVideos = false))
        fake.reading = Reading("brave.exe", "A film", 600_000, false)
        run(20)
        assertNull(service.state.value.now)
    }

    @Test
    fun holdingStillSavesTheOpenBlockAndDoesNotWriteItAgain() = rig {
        run(90) // long enough to have been saved while still open
        val rows = service.holdStill { saved() }
        assertEquals(1, rows.size)
        db.activityDao().deleteBlock(rows.single().id)
        service.stop()
        assertTrue(saved().isEmpty())
    }

    @Test
    fun stopSavesWhatIsOpen() = rig {
        run(20)
        assertTrue(saved().isEmpty())
        service.stop()
        assertEquals(1, saved().size)
        assertNull(service.state.value.now)
    }

    @Test
    fun aLongBlockIsSavedWhileItGoesOnAndNotSavedTwice() = rig {
        run(200)
        val during = saved()
        assertEquals(1, during.size)
        assertTrue(during[0].endMs - during[0].startMs >= 60_000)
        run(100)
        service.stop()
        val after = saved()
        assertEquals(1, after.size)
        assertTrue(after[0].endMs > during[0].endMs)
        assertEquals(during[0].id, after[0].id)
    }

    @Test
    fun pausedMeansNoReadingAndNoRows() = rig(TrackerService.Settings(paused = true)) {
        run(30)
        assertEquals(0, fake.reads)
        assertTrue(saved().isEmpty())
        assertEquals(true, service.state.value.paused)
        assertNull(service.state.value.now)
    }

    @Test
    fun pausingEndsTheOpenBlock() = rig {
        run(20)
        service.apply(TrackerService.Settings(paused = true))
        assertEquals(1, saved().size)
        run(20)
        assertEquals(1, saved().size)
        service.apply(TrackerService.Settings(paused = false))
        run(20)
        assertNotNull(service.state.value.now)
    }

    @Test
    fun anIgnoredProgramLeavesNothing() = rig(TrackerService.Settings(ignoredPrograms = listOf("code"))) {
        run(30)
        service.stop()
        assertTrue(saved().isEmpty())
    }

    @Test
    fun titlesCanBeLeftOut() = rig(TrackerService.Settings(recordTitles = false)) {
        run(20)
        service.stop()
        assertNull(saved()[0].title)
    }

    @Test
    fun theNowBlockIsShown() = rig {
        run(10)
        val nowBlock = service.state.value.now
        assertNotNull(nowBlock)
        assertEquals("Code.exe", nowBlock.process)
    }

    @Test
    fun aClosedDatabaseDoesNotStopTracking() = rig {
        run(10)
        db.close()
        fake.reading = Reading("chrome.exe", null, 0, false)
        run(30)
        service.stop()
        assertNotNull(service.state.value.saveError)
    }

    @Test
    fun visitsAreSavedAndLengthened() = rig {
        val dao = db.activityDao()
        val id = dao.insertVisit(SiteVisitEntity(startMs = 10, endMs = 20, site = "a.com", page = null, title = null, isPrivate = false, audibleMs = 0))
        dao.setVisitEnd(id, 50, 7)
        val v = dao.visitsBetween(0, 100).single()
        assertEquals(50, v.endMs)
        assertEquals(7, v.audibleMs)
        dao.deleteVisitsBefore(100)
        assertTrue(dao.visitsBetween(0, 100).isEmpty())
    }
}
