package com.lifetracker.app.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class AppTest {
    private val selected = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Selected")

    @Test
    fun theSidebarShowsTheNameAndEveryTab() = runComposeUiTest {
        setContent { App() }
        onNodeWithText("Kairos").assertExists()
        Tab.entries.forEach { onNodeWithTag("tab-${it.name}").assertExists() }
        onNodeWithText("Windows ${AppInfo.VERSION}").assertExists()
    }

    @Test
    fun theFirstPageIsTheTimeline() = runComposeUiTest {
        setContent { App() }
        onNodeWithTag("page-title").assertTextEquals("Timeline")
        onNodeWithTag("tab-Timeline").assert(selected)
    }

    @Test
    fun clickingATabOpensItsPage() = runComposeUiTest {
        setContent { App() }
        onNodeWithTag("tab-Habits").performClick()
        onNodeWithTag("page-title").assertTextEquals("Habits")
        onNodeWithTag("tab-Habits").assert(selected)
        onNodeWithTag("tab-Timeline").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Not selected"))
    }

    @Test
    fun theSettingsPageChoosesTheTheme() = runComposeUiTest {
        var latest = DesktopPrefs()
        setContent {
            var prefs by remember { mutableStateOf(DesktopPrefs()) }
            App(prefs, { prefs = it; latest = it })
        }
        onNodeWithTag("tab-Settings").performClick()
        onNodeWithText("System").assert(selected)
        onNodeWithText("Dark").performClick()
        onNodeWithText("Dark").assert(selected)
        assertEquals(com.lifetracker.app.ui.theme.ThemeMode.Dark, latest.theme)
        onNodeWithText("System").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Not selected"))
    }

    @Test
    fun theTrayChoicesAreSavedThroughThePrefs() = runComposeUiTest {
        var latest = DesktopPrefs()
        setContent {
            var prefs by remember { mutableStateOf(DesktopPrefs()) }
            App(prefs, { prefs = it; latest = it })
        }
        onNodeWithTag("tab-Settings").performClick()
        onNodeWithTag("toggle-start-in-tray").performClick()
        assertEquals(true, latest.startInTray)
        assertEquals(false, latest.closeToTray)
        onNodeWithTag("toggle-close-to-tray").performClick()
        assertEquals(true, latest.closeToTray)
    }

    @Test
    fun withoutATrayThoseChoicesAreNotOffered() = runComposeUiTest {
        setContent { App(trayAvailable = false) }
        onNodeWithTag("tab-Settings").performClick()
        onNodeWithText("The tray is not available on this computer.").assertExists()
        onNodeWithTag("toggle-start-in-tray").assertDoesNotExist()
    }

    @Test
    fun everyTabSaysWhatWillComeThere() {
        Tab.entries.forEach { assertEquals(false, it.coming.isBlank()) }
        assertEquals(listOf("Timeline", "Food", "Habits", "Money", "Stats", "Settings"), Tab.entries.map { it.label })
    }

    @Test
    fun theTitleIsTheName() {
        assertEquals("Kairos", AppInfo.WINDOW_TITLE)
    }
}
