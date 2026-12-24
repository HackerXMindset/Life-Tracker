package com.lifetracker.app.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import com.lifetracker.app.data.KairosDb
import com.lifetracker.app.plan.DayPlan
import com.lifetracker.app.ui.theme.KairosTheme
import com.lifetracker.app.ui.theme.ThemeMode
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.test.Test

/** The log, to-dos and notes under a day of the Timeline, against a real database. */
@OptIn(ExperimentalTestApi::class)
class DayPlanCardsTest {
    private val day = LocalDate.of(2026, 12, 20)
    private var ids = 0

    private fun onTimeline(block: ComposeUiTest.() -> Unit) {
        val file = File.createTempFile("cards", ".db")
        val db = KairosDb.open(file)
        try {
            val plan = DayPlan(db.entryDao(), db.planDao(), now = { LocalDateTime.of(2026, 12, 20, 10, 0) }, newId = { "id${++ids}" })
            runComposeUiTest {
                setContent {
                    KairosTheme(ThemeMode.Light) {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            TimelinePage(
                                loadDay = { _, _ -> emptyList() }, now = null, currentSite = null, today = { day }, zone = ZoneOffset.UTC,
                                plan = plan,
                            )
                        }
                    }
                }
                appears("entry-save")
                block()
            }
        } finally {
            db.close()
            file.delete()
        }
    }

    // The database answers on its own thread, so wait for what should show.
    private fun ComposeUiTest.appears(tag: String) =
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    private fun ComposeUiTest.goes(tag: String) =
        waitUntil(timeoutMillis = 10_000) { onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty() }

    private fun ComposeUiTest.click(tag: String) {
        onNodeWithTag(tag).performScrollTo().performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.type(tag: String, text: String) {
        onNodeWithTag(tag).performScrollTo().performTextInput(text)
        waitForIdle()
    }

    @Test
    fun anEmptyDayStillTakesALogEntry() = onTimeline {
        onNodeWithTag("day-empty").assertExists()
        click("entry-save")
        appears("entry-wrong")
        type("entry-from", "9:00")
        type("entry-to", "10:00")
        click("entry-activity-Study")
        type("entry-title", "Polity")
        click("entry-save")
        appears("entry-Polity")
        onNodeWithTag("entry-Polity").assertTextContains("09:00 to 10:00  Polity")

        click("entry-delete-Polity")
        goes("entry-Polity")
        click("plan-undo")
        appears("entry-Polity")
    }

    @Test
    fun aToDoIsAddedAndTicked() = onTimeline {
        type("todo-text", "Call home")
        click("todo-add")
        appears("todo-Call home")
        click("todo-tick-Call home")
        waitUntil(timeoutMillis = 10_000) {
            onAllNodes(hasTestTag("todo-tick-Call home") and hasText("✓")).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun aNoteIsAddedAndDeleted() = onTimeline {
        type("note-text", "Slept well")
        click("note-add")
        appears("note-id1")
        click("note-delete-id1")
        goes("note-id1")
        onNodeWithTag("plan-deleted").assertTextContains("Deleted a note.")
    }
}
