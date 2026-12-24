package com.lifetracker.app.plan

import com.lifetracker.app.data.KairosDatabase
import com.lifetracker.app.data.KairosDb
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class DayPlanTest {
    private val day = LocalDate.of(2026, 12, 20)
    private var ids = 0

    private fun withPlan(block: suspend (DayPlan, KairosDatabase) -> Unit) {
        val file = File.createTempFile("dayplan", ".db")
        val db = KairosDb.open(file)
        try {
            val plan = DayPlan(db.entryDao(), db.planDao(), now = { LocalDateTime.of(2026, 12, 20, 10, 0) }, newId = { "id${++ids}" })
            runBlocking { block(plan, db) }
        } finally {
            db.close()
            file.delete()
        }
    }

    @Test
    fun anEntryIsAddedChangedAndRemoved() = withPlan { plan, _ ->
        assertNull(plan.saveEntry(day, EntryDraft("9", "10:30", "Study", " Polity ", "chapter 3")))
        val added = plan.watch(day).first().entries.single()
        assertEquals("Polity", added.title)
        assertEquals(540, added.startMinute)
        assertEquals(630, added.endMinute)

        assertNull(plan.saveEntry(day, EntryDraft("9", "", "Study", "Polity"), editing = added))
        val changed = plan.watch(day).first().entries.single()
        assertEquals(added.id, changed.id)
        assertNull(changed.endMinute)

        plan.removeEntry(changed)
        assertTrue(plan.watch(day).first().entries.isEmpty())
        plan.restoreEntry(changed)
        assertEquals(listOf(changed), plan.watch(day).first().entries)
    }

    @Test
    fun whatIsWrongWithADraftIsSaidAndNothingIsSaved() = withPlan { plan, db ->
        assertNotNull(plan.saveEntry(day, EntryDraft("", "", "Study", "x")))
        assertNotNull(plan.saveEntry(day, EntryDraft("9", "later", "Study", "x")))
        assertNotNull(plan.saveEntry(day, EntryDraft("9", "", "", "x")))
        assertNotNull(plan.saveEntry(day, EntryDraft("9", "", "Study", "  ")))
        assertNotNull(plan.saveEntry(day, EntryDraft("23:00", "07:00", "Sleep", "Night")))
        assertTrue(db.entryDao().all().isEmpty())
    }

    @Test
    fun todayAlsoShowsWhatIsStillOpenBeforeAndAfter() = withPlan { plan, _ ->
        assertNull(plan.addTodo(day.minusDays(2), "Old"))
        assertNull(plan.addTodo(day.minusDays(1), "Done already"))
        assertNull(plan.addTodo(day, "Now", "5pm"))
        assertNull(plan.addTodo(day.plusDays(1), "Next"))
        plan.tick(plan.watch(day.minusDays(1)).first().todos.single())

        val today = plan.watch(day).first()
        assertEquals(listOf("Now"), today.todos.map { it.text })
        assertEquals(17 * 60, today.todos.single().minutes)
        assertEquals(listOf("Old"), today.leftOver.map { it.text })
        assertEquals(listOf("Next"), today.comingUp.map { it.text })
        assertTrue(plan.watch(day.minusDays(1)).first().leftOver.isEmpty())

        plan.moveTodo(today.leftOver.single(), day)
        assertEquals(setOf("Old", "Now"), plan.watch(day).first().todos.map { it.text }.toSet())
    }

    @Test
    fun aToDoIsTickedUntickedRemovedAndBroughtBack() = withPlan { plan, _ ->
        plan.addTodo(day, "Call")
        suspend fun one() = plan.watch(day).first().todos.single()
        plan.tick(one())
        assertTrue(one().done)
        assertEquals("2026-12-20T10:00:00", one().doneAt)
        plan.tick(one())
        assertFalse(one().done)
        assertNull(one().doneAt)

        val call = one()
        plan.removeTodo(call)
        assertTrue(plan.watch(day).first().todos.isEmpty())
        plan.restoreTodo(call)
        assertEquals(call, one())
    }

    @Test
    fun aDeletedNoteIsHiddenAndCanComeBack() = withPlan { plan, db ->
        assertFalse(plan.addNote(day, "   "))
        assertTrue(plan.addNote(day, "Slept well"))
        val note = plan.watch(day).first().notes.single()
        plan.removeNote(note)
        assertTrue(plan.watch(day).first().notes.isEmpty())
        assertEquals(1, db.planDao().allNotes().size)
        plan.restoreNote(note)
        assertEquals("Slept well", plan.watch(day).first().notes.single().text)
    }
}
