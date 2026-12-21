package com.lifetracker.app.tracking

import kotlin.test.Test
import kotlin.test.assertTrue

/** Runs the real Windows calls on the CI machine. It must never throw, whatever is (or is not) on screen. */
class WindowsReaderTest {
    @Test
    fun readingTheRealComputerDoesNotThrow() {
        if (!WindowsReader.isWindows) return
        val reader = WindowsReader()
        repeat(3) {
            val r = reader.read()
            assertTrue(r.idleMs >= 0, "idle time must not be negative, was ${r.idleMs}")
            if (r.process != null) assertTrue(r.process.isNotBlank())
        }
    }

    @Test
    fun theLockScreenProgramsAreLowerCase() {
        assertTrue(WindowsReader.LOCK_SCREEN_PROGRAMS.all { it == it.lowercase() })
    }
}
