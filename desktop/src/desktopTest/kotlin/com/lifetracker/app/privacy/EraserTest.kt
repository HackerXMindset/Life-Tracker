package com.lifetracker.app.privacy

import com.lifetracker.app.data.ActivityDatabase
import com.lifetracker.app.data.ActivityDb
import com.lifetracker.app.data.ProgramBlockEntity
import com.lifetracker.app.data.SiteVisitEntity
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking

class EraserTest {
    private fun withDb(body: suspend (ActivityDatabase) -> Unit) {
        val dir: File = Files.createTempDirectory("kairos-erase").toFile()
        val db = ActivityDb.open(File(dir, "a.db"))
        try { runBlocking { body(db) } } finally { db.close(); dir.deleteRecursively() }
    }

    private suspend fun ActivityDatabase.block(from: Long, to: Long) =
        activityDao().insertBlock(ProgramBlockEntity(startMs = from, endMs = to, process = "Code.exe", title = "t"))

    private suspend fun ActivityDatabase.blocks() = activityDao().blocksBetween(0, Long.MAX_VALUE).map { it.startMs to it.endMs }

    @Test
    fun onlyTheChosenTimeGoes() = withDb { db ->
        db.block(0, 50)        // before
        db.block(80, 120)      // crosses the start
        db.block(130, 150)     // inside
        db.block(180, 220)     // crosses the end
        db.block(300, 350)     // after
        assertEquals(3, Eraser(db.activityDao()).erase(100, 200))
        assertEquals(listOf(0L to 50L, 80L to 100L, 200L to 220L, 300L to 350L), db.blocks())
    }

    @Test
    fun aPeriodAroundTheWholeRangeIsCutInTwo() = withDb { db ->
        db.block(0, 1000)
        Eraser(db.activityDao()).erase(100, 200)
        assertEquals(listOf(0L to 100L, 200L to 1000L), db.blocks())
    }

    @Test
    fun websiteVisitsAreCutTheSameWay() = withDb { db ->
        db.activityDao().insertVisit(SiteVisitEntity(startMs = 50, endMs = 150, site = "a.com", page = null, title = null, isPrivate = false, audibleMs = 100))
        Eraser(db.activityDao()).erase(100, 200)
        val left = db.activityDao().visitsBetween(0, Long.MAX_VALUE).single()
        assertEquals(Triple(50L, 100L, 50L), Triple(left.startMs, left.endMs, left.audibleMs))
    }

    @Test
    fun anEmptyRangeTouchesNothing() = withDb { db ->
        db.block(0, 50)
        assertEquals(0, Eraser(db.activityDao()).erase(100, 100))
        assertEquals(listOf(0L to 50L), db.blocks())
    }
}
