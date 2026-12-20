package com.lifetracker.app.data

import java.io.File
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/** Room on the PC, running the phone's own habit tables and rules. */
class SpikeDatabaseTest {
    private fun habit(id: String, name: String) = HabitEntity(
        id = id, name = name, icon = "", category = "", color = 0xFF2E7D32, kind = HabitStats.KIND_YES_NO, quantKind = 0,
        unitLabel = "", target = 1.0, step = 1.0, anyAmount = false, startMinute = -1, durationMinutes = 0,
        startedOn = "2026-12-01", archived = false, sortOrder = 0, raw = "{}",
    )

    private fun withDb(block: suspend (SpikeDatabase) -> Unit) {
        val file = File.createTempFile("spike", ".db")
        val db = SpikeDb.open(file)
        try {
            runBlocking { block(db) }
        } finally {
            db.close()
            file.delete()
        }
    }

    @Test
    fun aHabitIsSavedAndReadBack() = withDb { db ->
        db.habitDao().upsertHabit(habit("h1", "Read"))
        val back = db.habitDao().habit("h1")
        assertNotNull(back)
        assertEquals("Read", back.name)
        assertEquals(1, db.habitDao().allHabits().size)
    }

    @Test
    fun aFlowSeesWhatWasWritten() = withDb { db ->
        db.habitDao().upsertHabits(listOf(habit("a", "Water"), habit("b", "Walk")))
        val seen = db.habitDao().observeHabits().first()
        assertEquals(setOf("Water", "Walk"), seen.map { it.name }.toSet())
    }

    @Test
    fun completionsFeedTheStreakRule() = withDb { db ->
        db.habitDao().upsertHabit(habit("h1", "Read"))
        val days = listOf("2026-12-17", "2026-12-18", "2026-12-19")
        db.habitDao().upsertCompletions(days.map { CompletionEntity("h1", it, 1.0, null) })
        val done = db.habitDao().completionsOf("h1").map { LocalDate.parse(it.date) }.toSet()
        val s = HabitStats.streaks(done, LocalDate.of(2026, 12, 19))
        assertEquals(3, s.current)
        assertEquals(3, s.best)
    }

    @Test
    fun theSameFileOpensAgainWithItsData() {
        val file = File.createTempFile("spike", ".db")
        try {
            val first = SpikeDb.open(file)
            runBlocking { first.habitDao().upsertHabit(habit("h1", "Read")) }
            first.close()
            val second = SpikeDb.open(file)
            val n = runBlocking { second.habitDao().allHabits().size }
            second.close()
            assertEquals(1, n)
        } finally {
            file.delete()
        }
    }

    @Test
    fun deletingByQueryWorks() = withDb { db ->
        db.habitDao().upsertHabit(habit("h1", "Read"))
        db.habitDao().upsertCompletion(CompletionEntity("h1", "2026-12-19", 1.0, 480))
        db.habitDao().deleteCompletion("h1", "2026-12-19")
        assertTrue(db.habitDao().completionsOf("h1").isEmpty())
    }
}
