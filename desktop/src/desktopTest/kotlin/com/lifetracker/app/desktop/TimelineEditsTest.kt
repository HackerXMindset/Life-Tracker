package com.lifetracker.app.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import com.lifetracker.app.timeline.DayEdit
import com.lifetracker.app.timeline.DayEdits
import com.lifetracker.app.timeline.Segment
import com.lifetracker.app.ui.theme.KairosTheme
import com.lifetracker.app.ui.theme.ThemeMode
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class TimelineEditsTest {
    private val day = LocalDate.of(2026, 12, 20)
    private val start = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    private val min = 60_000L
    private val first = Segment(start, start + 10 * min, "Code.exe", null, null)
    private val second = Segment(start + 20 * min, start + 30 * min, "Code.exe", null, null)

    private var latest = emptyList<DayEdit>()

    private fun ComposeUiTest.show() {
        setContent {
            var edits by remember { mutableStateOf(emptyList<DayEdit>()) }
            latest = edits
            KairosTheme(ThemeMode.Light) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    TimelinePage(
                        loadDay = { _, _ -> listOf(first, second) }, now = null, currentSite = null, today = { day }, zone = ZoneOffset.UTC,
                        edits = edits,
                        onEdit = { edits = DayEdits.add(edits, it, 1000) },
                        onUndo = { edits = DayEdits.remove(edits, it) },
                    )
                }
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.click(tag: String) {
        onNodeWithTag(tag).performScrollTo().performClick()
        waitForIdle()
    }

    @Test
    fun aRowCanBeHiddenAndBroughtBack() = runComposeUiTest {
        show()
        click("row-${first.startMs}")
        click("row-hide")
        onNodeWithTag("row-${first.startMs}").assertDoesNotExist()
        onNodeWithTag("stat-total").assertTextContains("10 min")
        onNodeWithTag("change-1000").assertTextContains("00:00 to 00:10: hidden")
        click("undo-1000")
        onNodeWithTag("row-${first.startMs}").assertExists()
        onNodeWithTag("stat-total").assertTextContains("20 min")
        assertEquals(emptyList(), latest)
    }

    @Test
    fun aRowCanBeGivenACategory() = runComposeUiTest {
        show()
        click("row-${first.startMs}")
        click("row-pick-Study")
        assertEquals(DayEdit(1000, DayEdit.Kind.Category, first.startMs, first.endMs, "Study"), latest.single())
        onNodeWithTag("category-Study").assertExists()
        onNodeWithTag("category-Work").assertExists()
    }

    @Test
    fun twoPeriodsCanBeJoined() = runComposeUiTest {
        show()
        click("row-${first.startMs}")
        click("row-join")
        onNodeWithTag("row-${second.startMs}").assertDoesNotExist()
        onNodeWithTag("stat-total").assertTextContains("30 min")
    }

    @Test
    fun hidingEverythingStillOffersTheWayBack() = runComposeUiTest {
        show()
        click("row-${first.startMs}")
        click("row-hide")
        click("row-${second.startMs}")
        click("row-hide")
        onNodeWithTag("day-empty").assertTextContains("Everything on this day is hidden.")
        onNodeWithTag("undo-1000").assertExists()
        onNodeWithTag("undo-1001").assertExists()
    }
}
