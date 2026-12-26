package com.lifetracker.app.desktop

import com.lifetracker.app.ui.theme.ThemeMode
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopPrefsTest {
    private val screen = Bounds(0, 0, 1920, 1080)

    @Test
    fun savedPrefsReadBackTheSame() {
        val p = DesktopPrefs(x = 40, y = 60, width = 900, height = 650, maximized = false, startInTray = true, closeToTray = false, alwaysOnDone = true, theme = ThemeMode.Dark)
        assertEquals(p, DesktopPrefs.parse(p.toJson()))
    }

    @Test
    fun noPlaceStaysNoPlace() {
        val back = DesktopPrefs.parse(DesktopPrefs().toJson())
        assertNull(back.x)
        assertNull(back.y)
    }

    @Test
    fun garbageOrNothingGivesTheDefaults() {
        assertEquals(DesktopPrefs(), DesktopPrefs.parse(null))
        assertEquals(DesktopPrefs(), DesktopPrefs.parse(""))
        assertEquals(DesktopPrefs(), DesktopPrefs.parse("not json at all"))
    }

    @Test
    fun oneWrongValueDoesNotSpoilTheRest() {
        val p = DesktopPrefs.parse("""{"width":"wide","height":600,"theme":"Purple","startInTray":true}""")
        assertEquals(DesktopPrefs.DEFAULT_WIDTH, p.width)
        assertEquals(600, p.height)
        assertEquals(ThemeMode.System, p.theme)
        assertTrue(p.startInTray)
    }

    @Test
    fun aMaximizedWindowKeepsItsOldSize() {
        val before = DesktopPrefs(x = 10, y = 20, width = 900, height = 600)
        val after = before.withWindow(floating = false, x = 0, y = 0, width = 1920, height = 1040)
        assertTrue(after.maximized)
        assertEquals(900, after.width)
        assertEquals(10, after.x)
        val back = after.withWindow(floating = true, x = 30, y = 30, width = 950, height = 640)
        assertFalse(back.maximized)
        assertEquals(950, back.width)
    }

    @Test
    fun aSensibleWindowIsKeptAsItWas() {
        val f = WindowFit.fit(DesktopPrefs(x = 100, y = 80, width = 1000, height = 700), listOf(screen))
        assertEquals(100, f.x)
        assertEquals(80, f.y)
        assertEquals(1000, f.width)
    }

    @Test
    fun aWindowOnAScreenThatIsGoneIsBroughtBack() {
        // Last time it was on a second monitor to the right; now there is only one.
        val f = WindowFit.fit(DesktopPrefs(x = 2400, y = 100, width = 1000, height = 700), listOf(screen))
        assertNull(f.x)
        assertNull(f.y)
    }

    @Test
    fun aSecondMonitorToTheLeftWorksWhenItIsThere() {
        val left = Bounds(-1920, 0, 1920, 1080)
        val f = WindowFit.fit(DesktopPrefs(x = -1500, y = 100, width = 1000, height = 700), listOf(left, screen))
        assertEquals(-1500, f.x)
    }

    @Test
    fun aWindowWhoseTitleBarIsOffTheTopIsBroughtBack() {
        val f = WindowFit.fit(DesktopPrefs(x = 100, y = -300, width = 1000, height = 700), listOf(screen))
        assertNull(f.x)
    }

    @Test
    fun aTinyOrHugeSizeIsPulledIntoRange() {
        val small = WindowFit.fit(DesktopPrefs(width = 100, height = 100), listOf(screen))
        assertEquals(DesktopPrefs.MIN_WIDTH, small.width)
        assertEquals(DesktopPrefs.MIN_HEIGHT, small.height)
        val huge = WindowFit.fit(DesktopPrefs(width = 9000, height = 9000), listOf(screen))
        assertEquals(1920, huge.width)
        assertEquals(1080, huge.height)
    }

    @Test
    fun theStoreWritesAndReadsAFile() {
        val dir = kotlin.io.path.createTempDirectory("kairos").toFile()
        try {
            val store = PrefsStore(File(File(dir, "Kairos"), "desktop.json"))
            assertEquals(DesktopPrefs(), store.load())
            val p = DesktopPrefs(width = 1234, closeToTray = true)
            store.save(p)
            assertEquals(p, store.load())
            assertFalse(File(dir, "Kairos/desktop.json.tmp").exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun aCorruptFileGivesTheDefaults() {
        val dir = kotlin.io.path.createTempDirectory("kairos").toFile()
        try {
            val f = File(dir, "desktop.json")
            f.writeText("{broken")
            assertEquals(DesktopPrefs(), PrefsStore(f).load())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun trackingChoicesAreSavedAndReadBack() {
        val prefs = DesktopPrefs(trackingPaused = true, ignoredPrograms = listOf("KeePass.exe", "Signal.exe"), recordTitles = false, countVideos = false, habitReminders = false, habitView = "Year", weighByDifficulty = true, waterGoalMl = 2500, glassMl = 300, weightGoalKg = 68.5, fastStartMs = 1_000L, fastGoalHours = 18)
        assertEquals(prefs, DesktopPrefs.parse(prefs.toJson()))
    }

    @Test
    fun oldPrefsWithoutTrackingChoicesGetTheDefaults() {
        val p = DesktopPrefs.parse("""{"width": 900, "height": 600}""")
        assertEquals(false, p.trackingPaused)
        assertEquals(emptyList(), p.ignoredPrograms)
        assertEquals(true, p.recordTitles)
    }

    @Test
    fun blankProgramNamesAreDropped() {
        val p = DesktopPrefs.parse("""{"ignoredPrograms": ["a.exe", "  ", ""]}""")
        assertEquals(listOf("a.exe"), p.ignoredPrograms)
    }
}
