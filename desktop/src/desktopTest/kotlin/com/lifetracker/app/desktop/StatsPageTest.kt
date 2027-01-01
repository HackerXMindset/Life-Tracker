package com.lifetracker.app.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import com.lifetracker.app.data.DeviceDay
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import com.lifetracker.app.timeline.DayView
import com.lifetracker.app.timeline.Segment
import com.lifetracker.app.ui.theme.KairosTheme
import com.lifetracker.app.ui.theme.ThemeMode
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class StatsPageTest {
    private val today = LocalDate.of(2026, 12, 23)
    private val min = 60_000L

    /** Half an hour of code every day from 1 December, an hour on the last day. */
    private fun load(date: LocalDate): List<Segment> {
        if (date.isBefore(LocalDate.of(2026, 12, 1)) || date.isAfter(today)) return emptyList()
        val start = DayView.dayRange(date, ZoneOffset.UTC).first + 9 * 60 * min
        val length = if (date == today) 60 else 30
        return listOf(Segment(start, start + length * min, "Code.exe", null, null))
    }

    private fun ComposeUiTest.show() {
        setContent {
            KairosTheme(ThemeMode.Light) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    StatsPage(loadDay = { d, _ -> load(d) }, now = null, today = { today }, zone = ZoneOffset.UTC)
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
    fun itOpensOnTheLastSevenDays() = runComposeUiTest {
        show()
        onNodeWithTag("stats-range").assertTextContains("17 Dec 2026 to 23 Dec 2026")
        onNodeWithTag("stats-total").assertTextContains("4 h 0 min")
        onNodeWithTag("stats-days").assertTextContains("7 of 7")
        onNodeWithTag("stats-change").assertTextContains("14% more than the 7 days before.")
        onNodeWithTag("stats-focus").assertTextContains("1 h 0 min, 23 Dec 2026, 09:00 to 10:00")
        onNodeWithTag("stats-trend").assertExists()
    }

    @Test
    fun earlierAndLaterMoveByTheWholeRange() = runComposeUiTest {
        show()
        click("stats-prev")
        onNodeWithTag("stats-range").assertTextContains("10 Dec 2026 to 16 Dec 2026")
        click("stats-next")
        onNodeWithTag("stats-range").assertTextContains("17 Dec 2026 to 23 Dec 2026")
    }

    @Test
    fun yourOwnDatesCanBeTyped() = runComposeUiTest {
        show()
        onNodeWithText("Own").performClick()
        waitForIdle()
        onNodeWithTag("stats-from").performTextReplacement("2026-11-01")
        onNodeWithTag("stats-to").performTextReplacement("2026-11-30")
        click("stats-show")
        onNodeWithTag("stats-empty").assertExists()
        onNodeWithTag("stats-to").performTextReplacement("soon")
        click("stats-show")
        onNodeWithTag("stats-wrong").assertExists()
    }

    @Test
    fun thePhonesTimeIsAddedWhenItHasSentSome() = runComposeUiTest {
        val phone = mapOf(today.toString() to DeviceDay(today.toString(), 0, 90, emptyList()))
        setContent {
            KairosTheme(ThemeMode.Light) {
                CompositionLocalProvider(LocalPhoneDays provides phone) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        StatsPage(loadDay = { d, _ -> load(d) }, now = null, today = { today }, zone = ZoneOffset.UTC)
                    }
                }
            }
        }
        waitForIdle()
        onNodeWithTag("stats-both-phone").assertTextContains("1 h 30 min")
        onNodeWithTag("stats-both").assertTextContains("5 h 30 min")
    }
}
