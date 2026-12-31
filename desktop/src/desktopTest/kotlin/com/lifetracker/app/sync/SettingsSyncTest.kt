package com.lifetracker.app.sync

import com.lifetracker.app.data.SettingsSync
import com.lifetracker.app.data.SharedSettings
import com.lifetracker.app.desktop.DesktopPrefs
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsSyncTest {
    private val root = Files.createTempDirectory("settings").toFile()
    private val shared = File(root, "shared").apply { mkdirs() }
    private var clock = 1_000L

    private inner class Device(name: String, var prefs: DesktopPrefs = DesktopPrefs()) {
        private val settings = PcSettings(File(root, name), now = { clock })

        fun look() {
            clock += 1000
            settings.exchange(shared, prefs) { change -> prefs = change(prefs) }
        }
    }

    @AfterTest
    fun close() {
        root.deleteRecursively()
    }

    @Test
    fun whatWasSetOnOneBeatsAnUntouchedDefaultAndLaterTheNewerChangeWins() {
        val first = Device("a", DesktopPrefs(waterGoalMl = 2500, moneyStartDay = 5))
        val second = Device("b", DesktopPrefs(moneyCurrency = "$"))
        repeat(2) {
            first.look()
            second.look()
        }
        assertEquals(2500, second.prefs.waterGoalMl)
        assertEquals(5, second.prefs.moneyStartDay)
        assertEquals("$", first.prefs.moneyCurrency)

        second.prefs = second.prefs.copy(fastStartMs = 123_456L, fastGoalHours = 18)
        second.look()
        first.look()
        assertEquals(123_456L to 18, first.prefs.fastStartMs to first.prefs.fastGoalHours)

        // Ended on the first one: it stays ended on both.
        first.prefs = first.prefs.copy(fastStartMs = 0)
        first.look()
        second.look()
        first.look()
        assertEquals(0L, second.prefs.fastStartMs)
        // One file each.
        assertEquals(2, shared.listFiles()!!.count { SettingsSync.deviceOf(it.name) != null })
    }

    @Test
    fun aValueThatCannotBeReadIsLeftAlone() {
        val prefs = DesktopPrefs()
        assertEquals(prefs, PcSettings.apply(prefs, mapOf(SharedSettings.WATER to "lots", SharedSettings.MONTH_DAY to "x", "other" to "1")))
    }
}
