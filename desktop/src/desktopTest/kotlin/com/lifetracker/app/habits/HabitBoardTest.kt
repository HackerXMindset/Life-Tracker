package com.lifetracker.app.habits

import com.lifetracker.app.data.FocusSessionData
import com.lifetracker.app.data.HabitEditor
import com.lifetracker.app.desktop.HabitIcons
import com.lifetracker.app.ui.IconSets
import java.time.ZoneId
import com.lifetracker.app.data.HabitForm
import com.lifetracker.app.data.HabitPlan
import com.lifetracker.app.data.HabitStats
import com.lifetracker.app.data.KairosDatabase
import com.lifetracker.app.data.KairosDb
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class HabitBoardTest {
    private val today = LocalDate.of(2026, 12, 23)
    private var ids = 0

    private fun withBoard(block: suspend (HabitBoard, KairosDatabase) -> Unit) {
        val file = File.createTempFile("habits", ".db")
        val db = KairosDb.open(file)
        try {
            val board = HabitBoard(db.habitDao(), db.planDao(), now = { LocalDateTime.of(2026, 12, 23, 10, 30) }, newId = { "h${++ids}" })
            runBlocking { block(board, db) }
        } finally {
            db.close()
            file.delete()
        }
    }

    private suspend fun HabitBoard.cards() = watch().first().cards

    @Test
    fun aNewHabitShowsAndIsTickedAndUndone() = withBoard { board, db ->
        assertNull(board.save(HabitForm(name = "Read", category = "Mind"), null))
        val card = board.cards().single()
        assertEquals("Read", card.habit.name)
        assertEquals(listOf("Mind"), db.habitDao().allCategories().map { it.name })

        val change = assertNotNull(board.tap(card.habit, today).change)
        val done = board.watch().first()
        assertTrue(done.cards.single().doneToday)
        assertEquals(1, done.progress.done)
        assertEquals("1", done.cards.single().streakText)
        assertEquals(10 * 60 + 30, db.habitDao().completion("h1", "2026-12-23")?.minuteOfDay)

        board.putBack(change)
        assertEquals(0, board.watch().first().progress.done)
    }

    @Test
    fun aCountedHabitAddsItsStepAndUndoGivesTheAmountBack() = withBoard { board, db ->
        board.save(HabitForm(name = "Water", kind = HabitStats.KIND_COUNTED, target = 8.0, step = 2.0, unitLabel = "glasses"), null)
        val habit = board.cards().single().habit
        board.tap(habit, today)
        val second = assertNotNull(board.tap(habit, today).change)
        assertEquals(4.0, board.cards().single().todayCount)
        board.putBack(second)
        assertEquals(2.0, board.cards().single().todayCount)
    }

    @Test
    fun daysThatHaveNotComeDoNothing() = withBoard { board, db ->
        board.save(HabitForm(name = "Read"), null)
        assertNull(board.tap(board.cards().single().habit, today.plusDays(1)).change)
        assertTrue(db.habitDao().allCompletions().isEmpty())
    }

    @Test
    fun aHabitOnlyFocusCanCompleteIsNotTickedByHand() = withBoard { board, db ->
        board.save(HabitForm(name = "Study", focusOnly = true), null)
        assertNotNull(board.tap(board.cards().single().habit, today).refusal)
        assertTrue(db.habitDao().allCompletions().isEmpty())
    }

    @Test
    fun aWrongFormIsRefusedWithThePhonesWords() = withBoard { board, db ->
        assertEquals("Give it a name.", board.save(HabitForm(), null))
        assertEquals("Pick at least one day of the week.", board.save(HabitForm(name = "x", plan = HabitPlan(interval = HabitPlan.WEEKDAYS)), null))
        assertTrue(db.habitDao().allHabits().isEmpty())
    }

    @Test
    fun changingKeepsWhatTheFormDoesNotShow() = withBoard { board, db ->
        board.save(HabitForm(name = "Read"), null)
        val habit = db.habitDao().allHabits().single()
        db.habitDao().upsertHabit(habit.copy(raw = habit.raw.dropLast(1) + ",\"keepMe\":7}"))
        assertNull(board.save(HabitForm(name = "Read more"), habit))
        val changed = db.habitDao().allHabits().single()
        assertEquals("Read more", changed.name)
        assertTrue("\"keepMe\":7" in changed.raw)
    }

    @Test
    fun archivedAndDeletedHabitsLeaveTheCardsAndComeBack() = withBoard { board, db ->
        board.save(HabitForm(name = "Read"), null)
        val habit = board.cards().single().habit
        board.setArchived(habit, true)
        assertEquals(listOf("Read"), board.watch().first().archived.map { it.name })
        board.setArchived(habit, false)
        val at = board.delete(habit)
        assertTrue(board.cards().isEmpty())
        board.restore(habit, at)
        assertEquals(listOf("Read"), board.cards().map { it.habit.name })
    }

    private suspend fun KairosDatabase.one() = habitDao().allHabits().single()

    @Test
    fun aHabitIsPausedResumedAndGivenRestDays() = withBoard { board, db ->
        board.save(HabitForm(name = "Run"), null)
        val before = board.setPaused(db.one(), true)
        assertTrue(board.cards().single().paused)
        board.undoRecord("h1", "vacations", before)
        assertTrue(!board.cards().single().paused)

        board.pauseFor(db.one(), 3)
        assertTrue(board.cards().single().rules.isPaused(today.plusDays(2)))
        assertTrue(!board.cards().single().rules.isPaused(today.plusDays(3)))
        board.togglePauseDay(db.one(), today)
        assertTrue(!board.cards().single().paused)

        // Wednesday is a rest day, and saving the form does not lose it.
        board.setRestDays(db.one(), listOf(3))
        assertNull(board.save(HabitForm(name = "Run far"), db.one()))
        assertTrue(board.cards().single().paused)
    }

    @Test
    fun aDayIsSetClearedAndExplained() = withBoard { board, db ->
        board.save(HabitForm(name = "Water", kind = HabitStats.KIND_COUNTED, target = 8.0, step = 1.0), null)
        board.setAmount(db.one(), today, 5.0)
        assertEquals(5.0, board.cards().single().todayCount)
        val cleared = assertNotNull(board.clearDay(db.one(), today).change)
        assertEquals(0.0, board.cards().single().todayCount)
        board.putBack(cleared)
        assertEquals(5.0, board.cards().single().todayCount)

        val yesterday = today.minusDays(1)
        board.setMissReason(db.one(), yesterday, "Sick")
        assertEquals("Sick", HabitEditor.missReasons(db.one().raw)[yesterday])
    }

    @Test
    fun notesAreAddedAndChangedButNeverEmptied() = withBoard { board, db ->
        board.save(HabitForm(name = "Read"), null)
        assertTrue(!board.addNote(db.one(), today, "  "))
        assertTrue(board.addNote(db.one(), today, "Good chapter"))
        val note = board.watchNotes().first().single()
        assertTrue(!board.editNote(note, ""))
        assertTrue(board.editNote(note, "Great chapter"))
        assertEquals("Great chapter", board.watchNotes().first().single().text)
    }

    @Test
    fun aFocusSessionTicksItsHabitOnce() = withBoard { board, db ->
        board.save(HabitForm(name = "Study", focusOnly = true), null)
        assertNotNull(board.tap(db.one(), today).refusal)
        val started = today.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        board.credit(FocusSessionData("s1", "h1", 25, 25 * 60, true, started, "Study"))
        board.credit(FocusSessionData("s2", "h1", 25, 25 * 60, true, started + 3_600_000, "Study"))
        assertTrue(board.cards().single().doneToday)
        assertEquals(1.0, db.habitDao().completion("h1", "2026-12-23")?.count)
    }

    @Test
    fun everyPictureInThePickerHasADrawing() {
        val names = IconSets.icons.flatMap { it.second }
        assertTrue(names.size > 100)
        assertEquals(emptyList(), names.filter { HabitIcons.shape(it) == null })
    }
}
