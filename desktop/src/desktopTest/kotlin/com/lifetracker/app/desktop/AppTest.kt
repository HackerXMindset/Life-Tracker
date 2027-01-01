package com.lifetracker.app.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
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
        onNodeWithText("Dark").performScrollTo().performClick()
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
        onNodeWithTag("toggle-start-in-tray").performScrollTo().performClick()
        assertEquals(true, latest.startInTray)
        assertEquals(true, latest.closeToTray)
        onNodeWithTag("toggle-close-to-tray").performScrollTo().performClick()
        assertEquals(false, latest.closeToTray)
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
        assertEquals(listOf("Timeline", "Focus", "Food", "Habits", "Money", "Stats", "Ask", "Settings"), Tab.entries.map { it.label })
    }

    @Test
    fun theTitleIsTheName() {
        assertEquals("Kairos", AppInfo.WINDOW_TITLE)
    }

    @Test
    fun theTimelineShowsWhatIsBeingTracked() = runComposeUiTest {
        var state by mutableStateOf(com.lifetracker.app.tracking.TrackerService.State())
        setContent { App(tracker = state) }
        onNodeWithTag("now-line").assertTextContains("Nothing is being counted", substring = true)
        state = com.lifetracker.app.tracking.TrackerService.State(
            now = com.lifetracker.app.tracking.Block(0, 5 * 60_000, "Code.exe", null),
        )
        onNodeWithTag("now-line").assertTextEquals("Code for 5 min")
        state = com.lifetracker.app.tracking.TrackerService.State(paused = true)
        onNodeWithTag("now-line").assertTextEquals("Tracking is paused.")
    }

    @Test
    fun theSettingsPageHoldsThePauseSwitchAndTheTitlesChoice() = runComposeUiTest {
        var latest = DesktopPrefs()
        setContent {
            var prefs by remember { mutableStateOf(DesktopPrefs()) }
            App(prefs, { prefs = it; latest = it })
        }
        onNodeWithTag("tab-Settings").performClick()
        onNodeWithTag("settings-Tracking").performClick()
        onNodeWithTag("toggle-pause").performScrollTo().performClick()
        assertEquals(true, latest.trackingPaused)
        onNodeWithTag("toggle-titles").performScrollTo().performClick()
        assertEquals(false, latest.recordTitles)
    }

    @Test
    fun programsCanBeAddedToAndRemovedFromTheIgnoreList() = runComposeUiTest {
        var latest = DesktopPrefs()
        setContent {
            var prefs by remember { mutableStateOf(DesktopPrefs()) }
            App(prefs, { prefs = it; latest = it })
        }
        onNodeWithTag("tab-Settings").performClick()
        onNodeWithTag("settings-Tracking").performClick()
        onNodeWithTag("ignore-input").performScrollTo().performTextInput("KeePass.exe")
        onNodeWithTag("ignore-add").performScrollTo().performClick()
        assertEquals(listOf("KeePass.exe"), latest.ignoredPrograms)
        onNodeWithTag("ignored-KeePass.exe").assertExists()
        // The same program again, in other letters, is not added twice.
        onNodeWithTag("ignore-input").performScrollTo().performTextInput("keepass")
        onNodeWithTag("ignore-add").performScrollTo().performClick()
        assertEquals(1, latest.ignoredPrograms.size)
        onNodeWithTag("ignore-remove-KeePass.exe").performScrollTo().performClick()
        assertEquals(emptyList(), latest.ignoredPrograms)
    }

    @Test
    fun theSettingsPageShowsThePairingCodeAndCanMakeANewOne() = runComposeUiTest {
        var renewed = 0
        val state = com.lifetracker.app.browser.BrowserLink.State(listening = true, port = 47821, code = "0123456789abcdef0123456789abcdef")
        setContent { App(browser = state, onRenewCode = { renewed++ }) }
        onNodeWithTag("tab-Settings").performClick()
        onNodeWithTag("settings-Tracking").performClick()
        onNodeWithTag("pairing-code").assertTextEquals("0123456789abcdef0123456789abcdef")
        onNodeWithTag("browser-status").assertTextContains("port 47821", substring = true)
        onNodeWithTag("renew-code").performScrollTo().performClick()
        assertEquals(1, renewed)
    }

    @Test
    fun aBusyPortIsSaidPlainly() = runComposeUiTest {
        setContent { App(browser = com.lifetracker.app.browser.BrowserLink.State(listening = false, port = 47821)) }
        onNodeWithTag("tab-Settings").performClick()
        onNodeWithTag("settings-Tracking").performClick()
        onNodeWithTag("browser-status").assertTextContains("used by another program", substring = true)
    }

    @Test
    fun startWithWindowsCanBeSwitchedAndShowsAProblem() = runComposeUiTest {
        var asked: Boolean? = null
        setContent { App(autostart = AutostartState(on = false, error = "Could not change it here"), onAutostart = { asked = it }) }
        onNodeWithTag("tab-Settings").performClick()
        onNodeWithTag("toggle-autostart").performScrollTo().performClick()
        assertEquals(true, asked)
        onNodeWithTag("autostart-error").assertTextEquals("Could not change it here")
    }

    @Test
    fun theTimelineNamesTheWebsiteInFront() = runComposeUiTest {
        setContent { App(browser = com.lifetracker.app.browser.BrowserLink.State(currentSite = "github.com")) }
        onNodeWithTag("site-line").assertTextEquals("Website: github.com")
    }

    private val day = java.time.LocalDate.of(2026, 12, 22)
    private fun daySegments(date: java.time.LocalDate): List<com.lifetracker.app.timeline.Segment> {
        if (date != day) return emptyList()
        val start = com.lifetracker.app.timeline.DayView.dayRange(date, java.time.ZoneId.systemDefault()).first
        val hour = 3_600_000L
        return listOf(
            com.lifetracker.app.timeline.Segment(start + 9 * hour, start + 9 * hour + 30 * 60_000, "Code.exe", null, "main.kt"),
            com.lifetracker.app.timeline.Segment(start + 10 * hour, start + 10 * hour + 10 * 60_000, "brave.exe", "github.com", "PR"),
        )
    }

    @Test
    fun theTimelineShowsTheDayWithProgramsAndWebsites() = runComposeUiTest {
        setContent { App(loadDay = { d, _ -> daySegments(d) }, today = { day }) }
        onNodeWithTag("day-title").assertTextEquals("Today")
        onNodeWithTag("stat-total").assertTextEquals("40 min")
        onNodeWithTag("day-strip").assertExists()
        onNodeWithTag("day-pie").assertExists()
        onNodeWithTag("program-Code").assertExists()
        onNodeWithTag("program-brave").assertExists()
        onNodeWithTag("site-github.com").assertExists()
        onNodeWithTag("day-next").assertIsNotEnabled()
    }

    @Test
    fun clickingTheStripSaysWhatWasInFront() = runComposeUiTest {
        setContent { App(loadDay = { d, _ -> daySegments(d) }, today = { day }) }
        onNodeWithTag("day-strip").performScrollTo().performTouchInput { click(Offset(width * 9.25f / 24f, height / 2f)) }
        onNodeWithTag("strip-readout").assertTextContains("Code (30 min)", substring = true)
    }

    @Test
    fun theDayCanBeChanged() = runComposeUiTest {
        val asked = mutableListOf<java.time.LocalDate>()
        setContent { App(loadDay = { d, _ -> asked.add(d); daySegments(d) }, today = { day }) }
        onNodeWithTag("day-prev").performScrollTo().performClick()
        onNodeWithTag("day-title").assertTextEquals("Yesterday")
        onNodeWithTag("day-empty").assertExists()
        assertEquals(day.minusDays(1), asked.last())
        onNodeWithTag("week-prev").performScrollTo().performClick()
        waitForIdle() // the new day is read after the screen redraws
        assertEquals(day.minusDays(8), asked.last())
        onNodeWithTag("day-today").performScrollTo().performClick()
        onNodeWithTag("day-title").assertTextEquals("Today")
        onNodeWithTag("day-2026-12-21").performScrollTo().performClick()
        onNodeWithTag("day-title").assertTextEquals("Yesterday")
    }

    @Test
    fun aDayThatCannotBeReadSaysSo() = runComposeUiTest {
        setContent { App(loadDay = { _, _ -> error("disk gone") }, today = { day }) }
        onNodeWithText("Could not read this day: disk gone").assertExists()
    }

    @Test
    fun theTimelineSortsTimeIntoCategoriesAndTheyCanBeChanged() = runComposeUiTest {
        var rules by mutableStateOf(com.lifetracker.app.timeline.CategoryRules())
        setContent {
            App(
                loadDay = { d, _ -> daySegments(d) }, today = { day },
                rules = rules, onCategory = { key, id -> rules = rules.with(key, id) },
            )
        }
        // Both Code and github.com are Work out of the box.
        onNodeWithTag("category-Work").assertExists()
        onNodeWithTag("change-site-github.com").performScrollTo().performClick()
        onNodeWithTag("pick-Study").performScrollTo().performClick()
        onNodeWithTag("category-Study").assertExists()
        onNodeWithTag("pick-Study").assertDoesNotExist()
        assertEquals("Study", rules.own["site:github.com"])
    }

    @Test
    fun switchingAPartOffRemovesItsTabAndSwitchingItOnBringsItBack() = runComposeUiTest {
        var latest = DesktopPrefs()
        setContent {
            var prefs by remember { mutableStateOf(DesktopPrefs()) }
            App(prefs, { prefs = it; latest = it })
        }
        onNodeWithTag("tab-Settings").performClick()
        onNodeWithTag("part-money").performScrollTo().performClick()
        assertEquals(setOf("money"), latest.offParts)
        onNodeWithTag("tab-Money").assertDoesNotExist()
        onNodeWithTag("part-money").performScrollTo().performClick()
        onNodeWithTag("tab-Money").assertExists()
    }

    @Test
    fun aTimelineThatIsOffIsNotTheFirstPage() = runComposeUiTest {
        setContent { App(DesktopPrefs(offParts = setOf("timeline"))) }
        onNodeWithTag("tab-Timeline").assertDoesNotExist()
        onNodeWithTag("page-title").assertTextEquals("Focus")
    }

    @Test
    fun websitesOffHidesTheExtensionSettings() = runComposeUiTest {
        setContent { App(DesktopPrefs(offParts = setOf("websites"))) }
        onNodeWithTag("tab-Settings").performClick()
        onNodeWithTag("settings-Tracking").performClick()
        onNodeWithTag("toggle-pause").assertExists()
        onNodeWithTag("pairing-code").assertDoesNotExist()
    }

    @Test
    fun yourCategoryRulesAreListedAndCanBeRemoved() = runComposeUiTest {
        var forgot: String? = null
        val key = com.lifetracker.app.timeline.CategoryRules.siteKey("github.com")
        setContent { App(rules = com.lifetracker.app.timeline.CategoryRules().with(key, "Friends"), onForgetCategory = { forgot = it }) }
        onNodeWithTag("tab-Settings").performClick()
        onNodeWithTag("settings-Goals").performClick()
        onNodeWithTag("rule-$key").assertTextEquals("github.com: Friends")
        onNodeWithTag("forget-$key").performScrollTo().performClick()
        assertEquals(key, forgot)
    }

    @Test
    fun habitRemindersAndTheMonthStartAreSetOnSettings() = runComposeUiTest {
        var latest = DesktopPrefs()
        setContent {
            var prefs by remember { mutableStateOf(DesktopPrefs()) }
            App(prefs, { prefs = it; latest = it })
        }
        onNodeWithTag("tab-Settings").performClick()
        onNodeWithTag("settings-Goals").performClick()
        onNodeWithTag("set-habit-reminders").performScrollTo().performClick()
        assertEquals(false, latest.habitReminders)
        onNodeWithTag("set-month-day").performScrollTo().performTextReplacement("15")
        assertEquals(15, latest.moneyStartDay)
    }

    @Test
    fun theTimelineShowsWhatThePhoneRecorded() = runComposeUiTest {
        val today = java.time.LocalDate.now()
        val at = System.currentTimeMillis()
        val rows = (1..10).map { com.lifetracker.app.data.DayRow(at, at + 60_000L, "app", "App $it") }
        setContent { App(phoneDays = mapOf(today.toString() to com.lifetracker.app.data.DeviceDay(today.toString(), 4321, 90, rows))) }
        onNodeWithTag("phone-totals").assertTextContains("4321 steps", substring = true)
        onNodeWithText("App 8").assertExists()
        onNodeWithText("App 9").assertDoesNotExist()
        onNodeWithTag("phone-more").performScrollTo().performClick()
        onNodeWithText("App 10").assertExists()
    }

    @Test
    fun withoutAPhoneThereIsNoPhoneCard() = runComposeUiTest {
        setContent { App() }
        onNodeWithTag("phone-day").assertDoesNotExist()
    }
}
