package com.lifetracker.app.desktop

import com.lifetracker.app.browser.BrowserLink
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BrowserTextTest {
    @Test
    fun noMessageYet() = assertTrue(BrowserText.lastSiteLine(BrowserLink.State(), 1000).startsWith("No website seen yet"))

    @Test
    fun lastMessageAgeInSecondsThenMinutes() {
        val s = BrowserLink.State(lastBeatMs = 0, currentSite = "a.com")
        assertEquals("Last message 12 s ago, now on a.com.", BrowserText.lastSiteLine(s, 12_000))
        assertEquals("Last message 5 min ago, now on a.com.", BrowserText.lastSiteLine(s, 300_000))
        assertEquals("Last message 0 s ago.", BrowserText.lastSiteLine(s.copy(currentSite = null), -5))
    }
}
