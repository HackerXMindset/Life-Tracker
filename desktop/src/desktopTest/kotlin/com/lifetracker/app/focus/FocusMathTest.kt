package com.lifetracker.app.focus

import com.lifetracker.app.timeline.CategoryRules
import com.lifetracker.app.timeline.Segment
import com.lifetracker.app.timeline.Total
import kotlin.test.Test
import kotlin.test.assertEquals

class FocusMathTest {
    private fun min(n: Long) = n * 60_000

    private fun seg(from: Long, to: Long, process: String, site: String? = null) = Segment(min(from), min(to), process, site, null)

    @Test
    fun onlyTheTimeTheTimerRanIsCounted() {
        val day = listOf(
            seg(0, 10, "Code.exe"),
            seg(10, 14, "brave.exe", "youtube.com"),
            seg(14, 16, "brave.exe", "instagram.com"),
            seg(16, 18, "Code.exe"),
            seg(18, 20, "brave.exe", "youtube.com"),
            seg(20, 22, "mystery.exe"),
            seg(30, 40, "brave.exe", "youtube.com"),
        )
        // Ran from 5 to 25; the 30-to-40 video is after it.
        val r = FocusMath.report(listOf(Span(min(5), min(25))), day, CategoryRules())
        assertEquals(min(20), r.totalMs)
        assertEquals(min(7), r.focusMs)
        assertEquals(min(8), r.distractionMs)
        assertEquals(min(2), r.otherMs)
        assertEquals(min(3), r.awayMs)
        // youtube then instagram is one trip away; youtube again after work is a second.
        assertEquals(2, r.visits)
        assertEquals(listOf(Total("youtube.com", min(6)), Total("instagram.com", min(2))), r.distractions)
    }

    @Test
    fun aPauseIsLeftOutAndTheOwnLabelWins() {
        val day = listOf(seg(0, 30, "brave.exe", "youtube.com"))
        val rules = CategoryRules().with(CategoryRules.siteKey("youtube.com"), "Study")
        val r = FocusMath.report(listOf(Span(min(0), min(10)), Span(min(20), min(30))), day, rules)
        assertEquals(min(20), r.totalMs)
        assertEquals(min(20), r.focusMs)
        assertEquals(0, r.visits)
    }
}
