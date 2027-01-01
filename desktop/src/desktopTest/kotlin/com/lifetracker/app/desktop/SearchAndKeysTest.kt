package com.lifetracker.app.desktop

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import com.lifetracker.app.browser.HistoryVisit
import com.lifetracker.app.browser.Pages
import com.lifetracker.app.search.Found
import com.lifetracker.app.search.Hit
import com.lifetracker.app.search.HitKind
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SearchAndKeysTest {
    private val today = LocalDate.of(2026, 12, 20)
    private val tabs = Tab.entries.toList()

    @Test
    fun theKeysMeanWhatTheHelpSays() {
        assertEquals(Command.Search, Shortcuts.of(Key.F, ctrl = true, alt = false, shift = false))
        assertEquals(Command.Search, Shortcuts.of(Key.K, ctrl = true, alt = false, shift = false))
        assertEquals(Command.OpenTab(0), Shortcuts.of(Key.One, ctrl = true, alt = false, shift = false))
        assertEquals(Command.OpenTab(6), Shortcuts.of(Key.NumPad7, ctrl = true, alt = false, shift = false))
        assertEquals(Command.Settings, Shortcuts.of(Key.Comma, ctrl = true, alt = false, shift = false))
        assertEquals(Command.MoveDay(-1), Shortcuts.of(Key.DirectionLeft, ctrl = false, alt = true, shift = false))
        assertEquals(Command.Today, Shortcuts.of(Key.MoveHome, ctrl = false, alt = true, shift = false))
        assertEquals(Command.Close, Shortcuts.of(Key.Escape, ctrl = false, alt = false, shift = false))
        // Typing is left alone: plain letters and arrows, and AltGr.
        assertNull(Shortcuts.of(Key.F, ctrl = false, alt = false, shift = false))
        assertNull(Shortcuts.of(Key.DirectionLeft, ctrl = false, alt = false, shift = false))
        assertNull(Shortcuts.of(Key.One, ctrl = true, alt = true, shift = false))
    }

    @Test
    fun daysMoveOnlyOnTheTimelineAndNeverPastToday() {
        val nav = Nav()
        assertTrue(nav.handle(Command.MoveDay(-1), tabs, today))
        assertEquals(today.minusDays(1), nav.day.value)
        assertTrue(nav.handle(Command.MoveDay(1), tabs, today))
        assertNull(nav.day.value)
        assertTrue(nav.handle(Command.MoveDay(1), tabs, today))
        assertNull(nav.day.value)

        assertTrue(nav.handle(Command.OpenTab(2), tabs, today))
        assertEquals(tabs[2], nav.tab)
        assertFalse(nav.handle(Command.MoveDay(-1), tabs, today))
        assertFalse(nav.handle(Command.Close, tabs, today))
        assertFalse(nav.handle(Command.OpenTab(20), tabs, today))
    }

    @Test
    fun aResultOpensItsPageOnItsDay() {
        val nav = Nav()
        nav.searching = true
        nav.show(Hit(HitKind.Log, today.minusDays(4), "x"), today)
        assertEquals(Tab.Timeline, nav.tab)
        assertEquals(today.minusDays(4), nav.day.value)
        assertFalse(nav.searching)
        nav.show(Hit(HitKind.Money, today.minusDays(4), "x"), today)
        assertEquals(Tab.Money, nav.tab)
        assertNull(nav.day.value)
    }

    @Test
    fun searchingFromTheSidebarAndPickingAResultOpensThatDay() = runComposeUiTest {
        val nav = Nav()
        val asked = mutableListOf<String>()
        setContent {
            App(nav = nav, today = { today }, search = { query ->
                asked.add(query)
                if (query == "polity") Found(listOf(Hit(HitKind.Log, today.minusDays(2), "Polity revision", "09:00"))) else Found()
            })
        }
        onNodeWithTag("open-search").performClick()
        onNodeWithTag("page-title").assertTextEquals("Search")
        onNodeWithTag("search-help").assertExists()
        onNodeWithTag("search-box").performTextInput("polity")
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("hit-Log-0").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("hit-Log-0").performClick()
        onNodeWithTag("page-title").assertTextEquals("Timeline")
        onNodeWithTag("day-subtitle").assertTextEquals("Friday, 18 December 2026")
        assertTrue("polity" in asked)
    }

    @Test
    fun theBrowsersHistoryIsReadOnlyWhenAskedFor() = runComposeUiTest {
        var reads = 0
        setContent {
            App(today = { today }, history = {
                reads++
                Pages(listOf(HistoryVisit(0L, "example.com", "https://example.com/", "Example", 0)), browsersFound = true)
            })
        }
        waitForIdle()
        assertEquals(0, reads)
        onNodeWithTag("history-read").performScrollTo().performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("history-0").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, reads)
    }
}
