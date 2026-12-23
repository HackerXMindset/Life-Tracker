package com.lifetracker.app.desktop

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StartWithWindowsTest {
    // A name of its own, so a test never touches the real "Kairos" entry of whoever runs it.
    private val name = "KairosTest-" + System.nanoTime()
    private val sw = StartWithWindows(name) { "\"C:\\Kairos\\Kairos.exe\" --hidden" }

    @AfterTest
    fun cleanUp() { sw.set(false) }

    @Test
    fun turningItOnAndOffRoundTripsThroughTheRegistry() {
        assertFalse(sw.isOn())
        assertTrue(sw.set(true), sw.lastError)
        assertTrue(sw.isOn())
        assertEquals("\"C:\\Kairos\\Kairos.exe\" --hidden", sw.registeredCommand())
        assertTrue(sw.set(false))
        assertFalse(sw.isOn())
        assertNull(sw.registeredCommand())
    }

    @Test
    fun theFirstRunSwitchesBothOnEvenOverAnOlderSavedOff() {
        val old = DesktopPrefs.parse("""{"closeToTray": false}""")
        val now = sw.alwaysOn(old)
        assertTrue(sw.isOn())
        assertTrue(now.closeToTray)
        assertTrue(now.alwaysOnDone)
    }

    @Test
    fun switchingThemOffLaterIsRespected() {
        val chosen = DesktopPrefs(closeToTray = false, alwaysOnDone = true)
        assertEquals(chosen, sw.alwaysOn(chosen))
        assertFalse(sw.isOn())
    }

    @Test
    fun aRunFromTheSourceChangesNothing() {
        val none = StartWithWindows(name) { null }
        val prefs = DesktopPrefs(closeToTray = false)
        assertEquals(prefs, none.alwaysOn(prefs))
    }

    @Test
    fun anEntryThatIsOnFollowsTheCopyThatRuns() {
        sw.set(true)
        val moved = StartWithWindows(name) { "\"D:\\Kairos\\Kairos.exe\" --hidden" }
        moved.refresh()
        assertEquals("\"D:\\Kairos\\Kairos.exe\" --hidden", moved.registeredCommand())
        sw.set(false)
        moved.refresh()
        assertFalse(moved.isOn())
    }

    @Test
    fun turningOffWhenItIsNotOnIsFine() = assertTrue(sw.set(false))

    @Test
    fun withoutAProgramPathItRefusesInsteadOfRegisteringJava() {
        val none = StartWithWindows(name) { null }
        assertFalse(none.set(true))
        assertFalse(none.isOn())
    }

    @Test
    fun theCommandIsTheQuotedExeWithHidden() {
        assertEquals("\"C:\\Users\\me\\AppData\\Local\\Kairos\\Kairos.exe\" --hidden", StartWithWindows.commandFor("C:\\Users\\me\\AppData\\Local\\Kairos\\Kairos.exe"))
    }

    @Test
    fun javaAndOddPathsAreNotRegistered() {
        assertNull(StartWithWindows.commandFor("C:\\Program Files\\Java\\bin\\java.exe"))
        assertNull(StartWithWindows.commandFor("C:\\Program Files\\Java\\bin\\javaw.exe"))
        assertNull(StartWithWindows.commandFor("/usr/bin/java"))
    }
}
