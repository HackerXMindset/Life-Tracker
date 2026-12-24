package com.lifetracker.app.data

import java.io.File
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/** The PC database: the phone's own tables and rules, running on the PC. */
class KairosDatabaseTest {
    private fun habit(id: String, name: String) = HabitEntity(
        id = id, name = name, icon = "", category = "", color = 0xFF2E7D32, kind = HabitStats.KIND_YES_NO, quantKind = 0,
        unitLabel = "", target = 1.0, step = 1.0, anyAmount = false, startMinute = -1, durationMinutes = 0,
        startedOn = "2026-12-01", archived = false, sortOrder = 0, raw = "{}",
    )

    private fun withDb(block: suspend (KairosDatabase) -> Unit) {
        val file = File.createTempFile("kairos", ".db")
        val db = KairosDb.open(file)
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
        val file = File.createTempFile("kairos", ".db")
        try {
            val first = KairosDb.open(file)
            runBlocking { first.habitDao().upsertHabit(habit("h1", "Read")) }
            first.close()
            val second = KairosDb.open(file)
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

    @Test
    fun entriesAndOneToDoCanBeRemoved() = withDb { db ->
        val id = db.entryDao().insert(EntryEntity(date = "2026-12-20", startMinute = 540, endMinute = null, category = "Study", title = "Test", note = ""))
        assertEquals("Test", db.entryDao().byId(id)?.title)
        db.entryDao().deleteById(id)
        assertTrue(db.entryDao().all().isEmpty())

        val todo = TodoEntity("t1", "Call", false, "2026-12-20", null, null, 0, "", "2026-12-20T10:00:00", null, "{}")
        db.planDao().upsertTodos(listOf(todo, todo.copy(id = "t2")))
        db.planDao().deleteTodo("t1")
        assertEquals(listOf("t2"), db.planDao().allTodos().map { it.id })
    }
}
