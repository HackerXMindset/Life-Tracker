package com.lifetracker.app.data

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** Reading a day must not get slower as the history grows. */
class ActivitySpeedTest {
    private fun withDb(block: suspend (ActivityDatabase, File) -> Unit) {
        val file = File.createTempFile("speed", ".db")
        val db = ActivityDb.open(file)
        try {
            runBlocking { block(db, file) }
        } finally {
            db.close()
            file.delete()
        }
    }

    private fun block(start: Long, end: Long, name: String) = ProgramBlockEntity(startMs = start, endMs = end, process = name, title = null)

    @Test
    fun aRangeHoldsWhatTouchesItAndNothingElse() = withDb { db, _ ->
        val dao = db.activityDao()
        dao.insertBlock(block(0, 100, "long-before"))
        dao.insertBlock(block(100, 1000, "ends-at-start"))
        dao.insertBlock(block(1000, 1500, "runs-in"))
        dao.insertBlock(block(1500, 1600, "inside"))
        dao.insertBlock(block(1900, 2500, "runs-out"))
        dao.insertBlock(block(2000, 2100, "starts-at-end"))
        assertEquals(listOf("runs-in", "inside", "runs-out"), dao.blocksBetween(1200, 2000).map { it.process })
        assertEquals(listOf("inside", "runs-out"), dao.blocksBetween(1500, 2000).map { it.process })
        assertEquals(dao.everyProgramBlockTouching(1200, 2000), dao.blocksBetween(1200, 2000))
    }

    @Test
    fun aWebsiteStillOpenFromBeforeIsFound() = withDb { db, _ ->
        val dao = db.activityDao()
        fun visit(start: Long, end: Long, site: String) = SiteVisitEntity(startMs = start, endMs = end, site = site, page = null, title = null, isPrivate = false, audibleMs = 0)
        dao.insertVisit(visit(0, 5000, "music.example"))
        dao.insertVisit(visit(100, 200, "a.example"))
        dao.insertVisit(visit(1100, 1200, "b.example"))
        assertEquals(listOf("music.example", "b.example"), dao.visitsBetween(1000, 2000).map { it.site })
    }

    /** Both halves of the query must search the index between two ends, or from the newest back, and never walk the table. */
    @Test
    fun theDayQueriesSearchTheIndex() = withDb { db, file ->
        db.activityDao().insertBlock(block(1, 2, "x"))
        val connection = BundledSQLiteDriver().open(file.absolutePath)
        try {
            for ((table, sql) in listOf("program_block" to BLOCKS_IN_RANGE, "site_visit" to VISITS_IN_RANGE)) {
                val plan = mutableListOf<String>()
                val statement = connection.prepare("EXPLAIN QUERY PLAN $sql")
                while (statement.step()) plan += statement.getText(3)
                statement.close()
                assertTrue(plan.any { "index_${table}_startMs (startMs>? AND startMs<?)" in it }, "$plan")
                assertTrue(plan.none { it.startsWith("SCAN $table") }, "$plan")
            }
        } finally {
            connection.close()
        }
    }
}
