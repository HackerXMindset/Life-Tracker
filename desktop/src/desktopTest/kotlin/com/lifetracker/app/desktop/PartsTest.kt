package com.lifetracker.app.desktop

import com.lifetracker.app.timeline.CategoryRules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PartsTest {
    @Test
    fun everythingStartsOnAndEveryTabShows() {
        val prefs = DesktopPrefs()
        Part.entries.forEach { assertEquals(true, Parts.isOn(prefs, it), it.id) }
        assertEquals(Tab.entries, Parts.tabs(prefs))
    }

    @Test
    fun aPartSwitchedOffHidesItsTabAndComesBack() {
        val off = Parts.set(DesktopPrefs(), Part.Money, false)
        assertEquals(false, Parts.isOn(off, Part.Money))
        assertEquals(false, Tab.Money in Parts.tabs(off))
        assertEquals(DesktopPrefs(), Parts.set(off, Part.Money, true))
    }

    @Test
    fun withEveryPartOffOnlySettingsIsLeft() {
        val off = Part.entries.fold(DesktopPrefs()) { prefs, part -> Parts.set(prefs, part, false) }
        assertEquals(listOf(Tab.Settings), Parts.tabs(off))
        assertEquals(Tab.Settings, Parts.landing(Tab.Timeline, Parts.tabs(off)))
    }

    @Test
    fun theSwitchesAreRememberedAndUnknownOnesAreDropped() {
        val off = Parts.set(Parts.set(DesktopPrefs(), Part.Websites, false), Part.Ai, false)
        assertEquals(off.offParts, DesktopPrefs.parse(off.toJson()).offParts)
        assertEquals(setOf("food"), DesktopPrefs.parse("""{"offParts":["food","teleport"]}""").offParts)
        assertEquals(emptySet(), DesktopPrefs.parse("{}").offParts)
    }

    @Test
    fun goalBoxesTakeNumbersAndEmptyMeansNoGoal() {
        assertEquals(0.0, SettingsInput.amount("  "))
        assertEquals(70.5, SettingsInput.amount("70,5"))
        assertNull(SettingsInput.amount("-1"))
        assertNull(SettingsInput.amount("many"))
    }

    @Test
    fun removingYourRuleBringsBackTheBuiltInOne() {
        val key = CategoryRules.siteKey("github.com")
        val mine = CategoryRules().with(key, "Friends")
        assertEquals("Friends", mine.ofKey(key).id)
        assertEquals("Work", mine.without(key).ofKey(key).id)
    }
}
