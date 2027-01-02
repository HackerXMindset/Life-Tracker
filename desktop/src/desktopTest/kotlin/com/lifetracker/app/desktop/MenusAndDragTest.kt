package com.lifetracker.app.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.runComposeUiTest
import com.lifetracker.app.data.HabitForm
import com.lifetracker.app.data.KairosDatabase
import com.lifetracker.app.data.KairosDb
import com.lifetracker.app.habits.HabitBoard
import com.lifetracker.app.plan.DayPlan
import com.lifetracker.app.ui.theme.KairosTheme
import com.lifetracker.app.ui.theme.ThemeMode
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

@OptIn(ExperimentalTestApi::class)
class MenusAndDragTest {
    @Test
    fun aDraggedCardTakesAPlaceOnceMoreThanHalfOverIt() {
        val heights = listOf(100, 100, 100)
        assertEquals(0, landing(heights, 0, 40f))
        assertEquals(1, landing(heights, 0, 60f))
        assertEquals(2, landing(heights, 0, 500f))
        assertEquals(1, landing(heights, 2, -60f))
        assertEquals(0, landing(heights, 2, -500f))
        assertEquals(1, landing(heights, 1, 0f))
        // A tall neighbour needs a longer pull, and the space between cards counts.
        assertEquals(0, landing(listOf(100, 300), 0, 140f))
        assertEquals(1, landing(listOf(100, 300), 0, 160f))
        assertEquals(0, landing(heights, 0, 55f, gap = 20))
        assertEquals(5, landing(heights, 5, 500f))
    }

    private fun board(file: File): Pair<KairosDatabase, HabitBoard> {
        val db = KairosDb.open(file)
        var ids = 0
        val board = HabitBoard(db.habitDao(), db.planDao(), now = { LocalDateTime.of(2027, 1, 2, 10, 0) }, newId = { "h${++ids}" })
        runBlocking { listOf("Read", "Walk", "Stretch").forEach { board.save(HabitForm(name = it), null) } }
        return db to board
    }

    private fun names(board: HabitBoard) = runBlocking { board.watch().first().cards.map { it.habit.name } }

    @Test
    fun habitsAreMovedAndTheArchivedOneKeepsItsPlace() {
        val file = File.createTempFile("habitorder", ".db")
        val (db, board) = board(file)
        try {
            runBlocking {
                val walk = db.habitDao().habit("h2")!!
                board.setArchived(walk, true)
                val stretch = db.habitDao().habit("h3")!!
                assertEquals(1, board.place(stretch, 0))
                assertEquals(listOf("Stretch", "Read"), names(board))
                assertEquals(listOf("h3", "h2", "h1"), db.habitDao().allHabits().sortedBy { it.sortOrder }.map { it.id })
                // Already there, and a habit that is not shown.
                assertNull(board.place(db.habitDao().habit("h3")!!, 0))
                assertNull(board.place(db.habitDao().habit("h2")!!, 0))
                // Past the end is the end, and the place returned puts it back.
                assertEquals(0, board.place(db.habitDao().habit("h3")!!, 99))
                assertEquals(listOf("Read", "Stretch"), names(board))
            }
        } finally {
            db.close()
            file.delete()
        }
    }

    private fun ComposeUiTest.appears(tag: String) =
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    private fun ComposeUiTest.top(name: String) = onNodeWithTag("habit-meta-$name").getUnclippedBoundsInRoot().top

    private fun ComposeUiTest.above(first: String, second: String) =
        waitUntil(timeoutMillis = 10_000) { runCatching { top(first) < top(second) }.getOrDefault(false) }

    @Test
    fun aHabitIsDraggedToAnotherPlaceAndPutBack() {
        val file = File.createTempFile("habitdrag", ".db")
        val (db, board) = board(file)
        try {
            runComposeUiTest {
                setContent {
                    KairosTheme(ThemeMode.Light) {
                        Column(Modifier.verticalScroll(rememberScrollState())) { HabitsScreen(board) }
                    }
                }
                appears("habit-drag-Read")
                above("Read", "Walk")
                onNodeWithTag("habit-drag-Read").performScrollTo().performMouseInput {
                    moveTo(center)
                    press()
                    repeat(40) { moveBy(Offset(0f, 30f)) }
                    release()
                }
                above("Walk", "Read")
                above("Stretch", "Read")
                onNodeWithTag("habits-undo").performScrollTo().performClick()
                above("Read", "Walk")
            }
        } finally {
            db.close()
            file.delete()
        }
    }

    @Test
    fun aRightClickOnACardOpensItsMenu() {
        val file = File.createTempFile("habitmenu", ".db")
        val (db, board) = board(file)
        try {
            runComposeUiTest {
                setContent {
                    KairosTheme(ThemeMode.Light) {
                        Column(Modifier.verticalScroll(rememberScrollState())) { HabitsScreen(board) }
                    }
                }
                appears("habit-drag-Walk")
                onNodeWithTag("habit-meta-Walk").performScrollTo().performMouseInput { rightClick() }
                waitForIdle()
                onNodeWithText("Move up").performClick()
                above("Walk", "Read")
                onNodeWithTag("habit-meta-Walk").performScrollTo().performMouseInput { rightClick() }
                waitForIdle()
                onNodeWithText("Delete habit").performClick()
                waitUntil(timeoutMillis = 10_000) { onAllNodesWithTag("habit-meta-Walk").fetchSemanticsNodes().isEmpty() }
                onNodeWithTag("habits-undo").performScrollTo().performClick()
                appears("habit-meta-Walk")
            }
        } finally {
            db.close()
            file.delete()
        }
    }

    @Test
    fun aRightClickOnAToDoCanFinishAndDeleteIt() {
        val file = File.createTempFile("todomenu", ".db")
        val db = KairosDb.open(file)
        val day = LocalDate.of(2027, 1, 2)
        try {
            val plan = DayPlan(db.entryDao(), db.planDao(), now = { LocalDateTime.of(2027, 1, 2, 10, 0) }, newId = { "t1" })
            runBlocking { plan.addTodo(day, "Call home") }
            runComposeUiTest {
                setContent {
                    KairosTheme(ThemeMode.Light) {
                        Column(Modifier.verticalScroll(rememberScrollState())) { DayPlanSection(plan, day, day) }
                    }
                }
                appears("todo-Call home")
                onNodeWithTag("todo-Call home").performScrollTo().performMouseInput { rightClick() }
                waitForIdle()
                onNodeWithText("Mark as done").performClick()
                waitUntil(timeoutMillis = 10_000) { runBlocking { db.planDao().todosOn(day.toString()).first().single().done } }
                waitForIdle()
                onNodeWithTag("todo-Call home").performScrollTo().performMouseInput { rightClick() }
                waitForIdle()
                onNodeWithText("Delete this to-do").performClick()
                waitUntil(timeoutMillis = 10_000) { onAllNodesWithTag("todo-Call home").fetchSemanticsNodes().isEmpty() }
                onNodeWithTag("plan-undo").performScrollTo().performClick()
                appears("todo-Call home")
            }
        } finally {
            db.close()
            file.delete()
        }
    }
}
