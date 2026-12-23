package com.lifetracker.app.timeline

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StatsMathTest {
    private val min = 60_000L
    private val day = LocalDate.of(2026, 12, 20)

    private fun seg(from: Long, to: Long, process: String = "Code.exe") = Segment(from * min, to * min, process, null, null)

    @Test
    fun totalsCountOnlyDaysThatWereUsed() {
        val stats = StatsMath.build(listOf(day to listOf(seg(0, 30)), day.plusDays(1) to emptyList(), day.plusDays(2) to listOf(seg(3000, 3010, "Slack.exe"))), CategoryRules())
        assertEquals(40 * min, stats.totalMs)
        assertEquals(2, stats.daysUsed)
        assertEquals(20 * min, stats.perDayMs)
        assertEquals(listOf("Code", "Slack"), stats.programs.map { it.name })
        assertEquals(listOf(30 * min, 0L, 10 * min), stats.bars.map { it.ms })
    }

    @Test
    fun aShortBreakKeepsTheStretchAndALongOneEndsIt() {
        val rules = CategoryRules()
        val list = listOf(seg(0, 20), seg(20, 24, "vlc.exe"), seg(24, 40), seg(46, 60))
        assertEquals(Stretch(0, 40 * min, 36 * min), StatsMath.longestFocus(list, rules))
    }

    @Test
    fun thingsThatAreNotFocusGiveNoStretch() {
        assertNull(StatsMath.longestFocus(listOf(seg(0, 60, "vlc.exe")), CategoryRules()))
    }

    @Test
    fun aLongRangeIsShownInWeeks() {
        val days = StatsMath.dates(day.minusDays(89), day).map { it to listOf(seg(0, 1)) }
        val stats = StatsMath.build(days, CategoryRules())
        assertEquals(true, stats.weekly)
        assertEquals(13, stats.bars.size)
        assertEquals(7 * min, stats.bars.first().ms)
        assertEquals(6 * min, stats.bars.last().ms)
    }

    @Test
    fun rangesAreCutToAYearAndTheOneBeforeIsTheSameLength() {
        assertEquals(366, StatsMath.dates(day.minusYears(20), day).size)
        assertEquals(emptyList(), StatsMath.dates(day, day.minusDays(1)))
        assertEquals(day.minusDays(13) to day.minusDays(7), StatsMath.before(day.minusDays(6), day))
    }

    @Test
    fun theChangeNeedsSomethingToCompareWith() {
        assertNull(StatsMath.change(10, 0))
        assertEquals(50, StatsMath.change(15, 10))
        assertEquals(-50, StatsMath.change(5, 10))
    }
}
