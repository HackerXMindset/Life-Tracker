package com.lifetracker.app.notes

import com.lifetracker.app.data.HabitForm
import com.lifetracker.app.data.KIND_EXPENSE
import com.lifetracker.app.data.KairosDatabase
import com.lifetracker.app.data.KairosDb
import com.lifetracker.app.data.MoneyEntryEntity
import com.lifetracker.app.habits.HabitBoard
import com.lifetracker.app.money.MoneyBoard
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class PcNotesTest {
    private val today = LocalDate.of(2026, 12, 20)
    private var time: LocalDateTime = today.atTime(20, 0)

    private fun withDb(block: suspend (KairosDatabase, PcNotes) -> Unit) {
        val dir = Files.createTempDirectory("notes").toFile()
        val db = KairosDb.open(File(dir, "kairos.db"))
        try {
            val notes = PcNotes(db.moneyDao(), db.habitDao(), db.foodDao(), db.entryDao(), File(dir, "notes.json")) { time }
            runBlocking { block(db, notes) }
        } finally {
            db.close()
            dir.deleteRecursively()
        }
    }

    @Test
    fun theEveningNoteComesOnceAndOnlyAfterNine() = withDb { db, notes ->
        HabitBoard(db.habitDao(), db.planDao(), now = { time }).save(HabitForm(name = "Read"), null)
        val wanted = NotesWanted(budget = false, evening = true)
        assertTrue(notes.due(wanted).isEmpty())
        time = today.atTime(21, 5)
        val note = notes.due(wanted).single()
        assertEquals("Habits left: Read. No food logged today. Nothing in your log today.", note.text)
        assertTrue(notes.due(wanted).isEmpty())
        time = today.plusDays(1).atTime(21, 0)
        assertEquals(1, notes.due(wanted).size)
    }

    @Test
    fun aBudgetWarnsOnceAtEachLine() = withDb { db, notes ->
        val money = MoneyBoard(db.moneyDao()) { today }
        money.start()
        money.saveBudget("", "", 1000.0)
        val wanted = NotesWanted(budget = true, evening = false, currency = "₹")
        suspend fun spend(id: String, amount: Double) =
            db.moneyDao().upsertEntry(MoneyEntryEntity(id, today.toString(), KIND_EXPENSE, "x-food", "Food", amount, "", ""))

        spend("a", 500.0)
        assertTrue(notes.due(wanted).isEmpty())
        spend("b", 350.0)
        assertContains(notes.due(wanted).single().text, "85% of this month's budget: ₹850 of ₹1000")
        assertTrue(notes.due(wanted).isEmpty())
        spend("c", 300.0)
        assertContains(notes.due(wanted).single().text, "You passed this month's budget")
        assertTrue(notes.due(wanted).isEmpty())
    }
}
