package com.lifetracker.app.plan

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ClockTextTest {
    @Test
    fun theUsualWaysOfWritingATime() {
        assertEquals(9 * 60, ClockText.parse("9"))
        assertEquals(9 * 60 + 30, ClockText.parse(" 9:30 "))
        assertEquals(9 * 60 + 30, ClockText.parse("0930"))
        assertEquals(9 * 60 + 30, ClockText.parse("930"))
        assertEquals(21 * 60 + 15, ClockText.parse("21.15"))
        assertEquals(21 * 60, ClockText.parse("9 pm"))
        assertEquals(0, ClockText.parse("12am"))
        assertEquals(12 * 60, ClockText.parse("12 p.m."))
    }

    @Test
    fun whatIsNotATime() {
        listOf("", "soon", "24:00", "9:60", "13pm", "0 am", "9:5").forEach { assertNull(ClockText.parse(it), it) }
    }

    @Test
    fun shownWithTwoDigits() {
        assertEquals("00:05", ClockText.format(5))
        assertEquals("23:59", ClockText.format(1439))
    }
}
