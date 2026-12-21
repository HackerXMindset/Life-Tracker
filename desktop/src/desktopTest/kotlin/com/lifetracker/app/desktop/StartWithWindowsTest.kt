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
