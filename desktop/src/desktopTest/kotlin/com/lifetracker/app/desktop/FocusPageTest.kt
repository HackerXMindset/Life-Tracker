package com.lifetracker.app.desktop

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import com.lifetracker.app.data.FocusSessionData
import com.lifetracker.app.data.FocusTimer
import com.lifetracker.app.focus.FocusDesk
import com.lifetracker.app.focus.Kept
import com.lifetracker.app.focus.Running
import com.lifetracker.app.focus.Span
import com.lifetracker.app.timeline.Segment
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class FocusPageTest {
    private val now = 1_700_000_000_000L

    private fun openFocus(state: FocusDesk.State, actions: FocusActions, test: androidx.compose.ui.test.ComposeUiTest, segments: List<Segment> = emptyList()) {
        test.setContent { App(focus = state, focusActions = actions, loadDay = { _, _ -> segments }) }
        test.onNodeWithTag("tab-Focus").performClick()
        test.waitForIdle()
    }

    @Test
    fun aSessionIsStartedWithTheChosenLengthAndLabel() = runComposeUiTest {
        var started: Triple<String, Int, Int>? = null
        openFocus(FocusDesk.State(), FocusActions(start = { l, m, b -> started = Triple(l, m, b) }), this)
        onNodeWithTag("focus-label").performTextInput("Maths")
        onNodeWithText("50 min").performClick()
        onNodeWithText("5 min").performClick()
        onNodeWithTag("focus-start").performScrollTo().performClick()
        assertEquals(Triple("Maths", 50, 5), started)
    }

    @Test
    fun ownMinutesWin() = runComposeUiTest {
        var minutes = -1
        openFocus(FocusDesk.State(), FocusActions(start = { _, m, _ -> minutes = m }), this)
        onNodeWithTag("focus-own").performTextInput("40")
        onNodeWithTag("focus-start").performScrollTo().performClick()
        assertEquals(40, minutes)
    }

    @Test
    fun aRunningTimerShowsTheTimeLeftAndCanBePaused() = runComposeUiTest {
        var paused = 0
        val running = Running(FocusTimer.start("", "Maths", 25, 0, 0, false, now))
        openFocus(FocusDesk.State(running = running, nowMs = now + 61_000), FocusActions(pause = { paused++ }), this)
        onNodeWithTag("focus-clock").assertTextEquals("23:59")
        onNodeWithTag("focus-pause").performScrollTo().performClick()
        assertEquals(1, paused)
        onNodeWithTag("focus-start").assertDoesNotExist()
    }

    @Test
    fun theWordsOfAReport() {
        val zone = ZoneId.of("Asia/Kolkata")
        val kept = Kept(FocusSessionData("a", "", 25, 1500, true, now, "Maths"), listOf(Span(now, now + 1_500_000)))
        assertEquals("Wed 15 Nov, 03:43, 25 min, Maths", FocusText.line(kept, zone))
        val report = com.lifetracker.app.focus.FocusReport(1_500_000, 1_200_000, 180_000, 0, 120_000, listOf(com.lifetracker.app.timeline.Total("youtube.com", 180_000)), 1)
        assertEquals(
            listOf("Focus apps and sites: 20 min", "Distractions: 3 min, 1 time", "    youtube.com: 3 min", "Away or not recorded: 2 min"),
            FocusText.report(report),
        )
    }
}
