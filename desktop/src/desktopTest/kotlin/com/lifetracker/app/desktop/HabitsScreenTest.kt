package com.lifetracker.app.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.runComposeUiTest
import com.lifetracker.app.data.HabitMode
import com.lifetracker.app.data.KairosDb
import com.lifetracker.app.habits.HabitBoard
import com.lifetracker.app.ui.theme.KairosTheme
import com.lifetracker.app.ui.theme.ThemeMode
import java.io.File
import java.time.LocalDateTime
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class HabitsScreenTest {
    // The database answers on its own thread, so wait for what should show.
    private fun ComposeUiTest.appears(tag: String) =
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    private fun ComposeUiTest.click(tag: String) {
        onNodeWithTag(tag).performScrollTo().performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.says(tag: String, words: String) = waitUntil(timeoutMillis = 10_000) {
        runCatching { onNodeWithTag(tag).assertTextContains(words, substring = true) }.isSuccess
    }

    @Test
    fun aHabitIsMadeTickedAndUndone() {
        val file = File.createTempFile("habitui", ".db")
        val db = KairosDb.open(file)
        var ids = 0
        try {
            val board = HabitBoard(db.habitDao(), db.planDao(), now = { LocalDateTime.of(2026, 12, 23, 10, 0) }, newId = { "h${++ids}" })
            runComposeUiTest {
                setContent {
                    KairosTheme(ThemeMode.Light) {
                        Column(Modifier.verticalScroll(rememberScrollState())) { HabitsScreen(board) }
                    }
                }
                appears("habits-empty")
                click("habit-new")
                click("habit-save")
                appears("habit-wrong")
                onNodeWithTag("habit-name").performScrollTo().performTextInput("Read")
                click("habit-save")
                appears("habit-tick-Read")
                says("habits-today", "0 of 1 done today")

                click("habit-tick-Read")
                says("habits-today", "1 of 1 done today")
                says("habit-meta-Read", "Streak 1")

                click("habits-undo")
                says("habits-today", "0 of 1 done today")

                click("habit-day-Read-2026-12-22")
                says("habit-meta-Read", "Streak 1")
            }
        } finally {
            db.close()
            file.delete()
        }
    }

    @Test
    fun aReminderTypedIsSavedWithTheHabit() {
        val file = File.createTempFile("habitrem", ".db")
        val db = KairosDb.open(file)
        try {
            val board = HabitBoard(db.habitDao(), db.planDao(), now = { LocalDateTime.of(2026, 12, 23, 10, 0) }, newId = { "h1" })
            runComposeUiTest {
                setContent {
                    KairosTheme(ThemeMode.Light) {
                        Column(Modifier.verticalScroll(rememberScrollState())) { HabitsScreen(board) }
                    }
                }
                appears("habits-empty")
                click("habit-new")
                onNodeWithTag("habit-name").performScrollTo().performTextInput("Read")
                onNodeWithTag("reminder-at").performScrollTo().performTextInput("8:00")
                click("reminder-add")
                appears("reminder-08:00")
                // Typed but not added: saving keeps it too.
                onNodeWithTag("reminder-at").performScrollTo().performTextInput("21:30")
                click("habit-save")
                appears("habit-tick-Read")
                click("habit-edit-Read")
                appears("reminder-08:00")
                appears("reminder-21:30")
            }
        } finally {
            db.close()
            file.delete()
        }
    }

    @Test
    fun theMonthAndYearViewsShowAndTickDays() {
        val file = File.createTempFile("habitviews", ".db")
        val db = KairosDb.open(file)
        try {
            val board = HabitBoard(db.habitDao(), db.planDao(), now = { LocalDateTime.of(2026, 12, 23, 10, 0) }, newId = { "h1" })
            var mode by mutableStateOf(HabitMode.Month)
            runComposeUiTest {
                setContent {
                    KairosTheme(ThemeMode.Light) {
                        Column(Modifier.verticalScroll(rememberScrollState())) { HabitsScreen(board, mode = mode, onMode = { mode = it }) }
                    }
                }
                appears("habits-empty")
                click("habit-new")
                onNodeWithTag("habit-name").performScrollTo().performTextInput("Read")
                click("habit-save")
                appears("habit-day-Read-2026-12-01")
                click("habit-day-Read-2026-12-22")
                says("habit-meta-Read", "Streak 1")

                click("habits-view-Year")
                appears("habit-day-Read-2026-01-05")
                click("habit-day-Read-2026-12-23")
                says("habit-meta-Read", "Streak 2")

                click("habits-view-Week")
                waitUntil(timeoutMillis = 10_000) { onAllNodesWithTag("habit-day-Read-2026-12-01").fetchSemanticsNodes().isEmpty() }
                appears("habit-day-Read-2026-12-21")
            }
        } finally {
            db.close()
            file.delete()
        }
    }

    @Test
    fun moreOpensForPausesDaysAndNotesAndTheFormTakesStepsAndPictures() {
        val file = File.createTempFile("habitmore", ".db")
        val db = KairosDb.open(file)
        try {
            val board = HabitBoard(db.habitDao(), db.planDao(), now = { LocalDateTime.of(2026, 12, 23, 10, 0) }, newId = { "h${System.nanoTime()}" })
            runComposeUiTest {
                setContent {
                    KairosTheme(ThemeMode.Light) {
                        Column(Modifier.verticalScroll(rememberScrollState())) { HabitsScreen(board) }
                    }
                }
                appears("habits-empty")
                click("habit-new")
                onNodeWithTag("habit-name").performScrollTo().performTextInput("Read")
                click("habit-pictures-Study")
                click("habit-picture-bookOpen")
                click("habit-step-add")
                onNodeWithTag("habit-step-title-0").performScrollTo().performTextInput("Ten pages")
                click("habit-save")
                appears("habit-step-Ten pages")

                // A right click picks the day without ticking it.
                appears("habit-day-Read-2026-12-22")
                onNodeWithTag("habit-day-Read-2026-12-22").performScrollTo().performMouseInput { rightClick() }
                appears("day-picked-Read")
                says("day-picked-Read", "22 Dec")
                says("habits-today", "0 of 1 done today")

                onNodeWithTag("note-text-Read").performScrollTo().performTextInput("Long book")
                click("note-save-Read")
                appears("note-Read")

                click("pause-Read")
                says("habit-meta-Read", "Paused")
                click("habits-undo")
                waitUntil(timeoutMillis = 10_000) {
                    runCatching { onNodeWithTag("habit-meta-Read").assertTextContains("Paused", substring = true) }.isFailure
                }
            }
        } finally {
            db.close()
            file.delete()
        }
    }
}
