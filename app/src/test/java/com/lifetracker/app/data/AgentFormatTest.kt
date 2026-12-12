package com.lifetracker.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The assistant's reply is shown with bold and dots for lists, and the prompt asks for the post-like style. */
class AgentFormatTest {
    @Test
    fun boldPartsAreSplitOut() {
        val s = AgentFormat.spans("You spent **₹1,200** on food.\nThat is **40%** of the month.")
        assertEquals(listOf("You spent ", "₹1,200", " on food.\nThat is ", "40%", " of the month."), s.map { it.text })
        assertEquals(listOf(false, true, false, true, false), s.map { it.bold })
    }

    @Test
    fun listLinesGetADotAndOddMarksStayText() {
        assertEquals("• one\n• two", AgentFormat.plain("- one\n* two"))
        assertEquals("a **b", AgentFormat.plain("a **b"))
        assertEquals("2 * 3 = 6", AgentFormat.plain("2 * 3 = 6"))
        assertEquals("", AgentFormat.plain("   "))
        assertTrue(AgentFormat.spans("plain words").none { it.bold })
    }

    @Test
    fun noPairAcrossLinesAndNoEmptyBold() {
        assertEquals("**\nx**", AgentFormat.plain("**\nx**"))
        assertEquals("****", AgentFormat.plain("****"))
    }

    @Test
    fun promptAsksForShortStackedLinesAndDropsTheOldCap() {
        val prompt = AgentRules.prompt("", emptyList(), "hi", "2026-12-12", "Sat 20:00", false)
        assertTrue(prompt.contains("Style of \"reply\""))
        assertTrue(prompt.contains("emoji"))
        assertFalse(prompt.contains("one or two short sentences"))
    }
}
