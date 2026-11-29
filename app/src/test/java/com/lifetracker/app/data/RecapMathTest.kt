package com.lifetracker.app.data

import com.lifetracker.app.data.RecapMath.Metric
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class RecapMathTest {
    private val d0 = LocalDate.of(2026, 11, 1)

    private fun day(offset: Int, vararg v: Pair<Metric, Double>) = RecapMath.Day(d0.plusDays(offset.toLong()), v.toMap())

    @Test
    fun usualIsTheAverageOfTheSevenDaysBeforeAndSkipsDaysWithNoData() {
        val days = listOf(day(0, Metric.STUDIED to 60.0), day(1), day(2, Metric.STUDIED to 120.0), day(8, Metric.STUDIED to 999.0))
        assertEquals(90.0, RecapMath.usual(days, Metric.STUDIED, d0.plusDays(7))!!, 0.001)
        // The window moves with the day: a day 8 days on no longer sees the first one, and the day itself is never part of "usual".
        assertEquals(120.0, RecapMath.usual(days, Metric.STUDIED, d0.plusDays(8))!!, 0.001)
        assertNull(RecapMath.usual(days, Metric.STUDIED, d0))
        assertNull(RecapMath.usual(days, Metric.PHONE, d0.plusDays(7)))
    }

    @Test
    fun changeIsAPercentAndSmallMovesCountAsTheSame() {
        assertEquals(40, RecapMath.change(140.0, 100.0))
        assertEquals(-20, RecapMath.change(80.0, 100.0))
        assertEquals(0, RecapMath.change(103.0, 100.0))
        assertNull(RecapMath.change(null, 100.0))
        assertNull(RecapMath.change(50.0, null))
        assertNull(RecapMath.change(50.0, 0.0))
    }

    @Test
    fun aDayIsComparedWithTheWeekBefore() {
        val days = (0..6).map { day(it, Metric.SLEEP to 420.0) } + day(7, Metric.SLEEP to 336.0)
        val line = RecapMath.forDay(days, d0.plusDays(7)).first { it.metric == Metric.SLEEP }
        assertEquals(336.0, line.value!!, 0.001)
        assertEquals(420.0, line.usual!!, 0.001)
        assertEquals(-20, line.change)
        assertEquals("−20% vs usual", RecapMath.changeText(line))
        // The little chart is the 7 days up to the day itself.
        assertEquals(7, line.daily.size)
        assertEquals(336.0, line.daily.last()!!, 0.001)
        assertEquals(420.0, line.daily.first()!!, 0.001)
    }

    @Test
    fun aWeekIsTheDailyAverageWithOneNumberPerDay() {
        val days = (0..6).map { day(it, Metric.STEPS to 4000.0) } + (7..13).map { day(it, Metric.STEPS to if (it == 13) 10_000.0 else 6000.0) }
        val line = RecapMath.forWeek(days, d0.plusDays(13)).first { it.metric == Metric.STEPS }
        assertEquals(6571.4, line.value!!, 0.1)
        assertEquals(4000.0, line.usual!!, 0.001)
        assertEquals(64, line.change)
        assertEquals(7, line.daily.size)
        assertEquals(10_000.0, line.daily.last()!!, 0.001)
    }

    @Test
    fun lessPhoneTimeAndMoreStudyingAreGoodNews() {
        val days = (0..6).map { day(it, Metric.PHONE to 300.0, Metric.STUDIED to 60.0) } + day(7, Metric.PHONE to 150.0, Metric.STUDIED to 120.0)
        val lines = RecapMath.forDay(days, d0.plusDays(7))
        assertEquals(true, RecapMath.isGood(lines.first { it.metric == Metric.PHONE }))
        assertEquals(true, RecapMath.isGood(lines.first { it.metric == Metric.STUDIED }))
    }

    @Test
    fun moreSpendingIsTheWatchPoint() {
        val days = (0..6).map { day(it, Metric.SPENT to 200.0, Metric.STEPS to 5000.0) } + day(7, Metric.SPENT to 600.0, Metric.STEPS to 8000.0)
        val lines = RecapMath.forDay(days, d0.plusDays(7))
        val (best, worst) = RecapMath.highlights(lines)
        assertEquals(Metric.STEPS, best?.metric)
        assertEquals(Metric.SPENT, worst?.metric)
        assertFalse(RecapMath.isGood(lines.first { it.metric == Metric.SPENT })!!)
    }

    @Test
    fun noChangeMeansNoHighlight() {
        val days = (0..7).map { day(it, Metric.SLEEP to 420.0) }
        val (best, worst) = RecapMath.highlights(RecapMath.forDay(days, d0.plusDays(7)))
        assertNull(best)
        assertNull(worst)
    }

    @Test
    fun headlineListsTheFirstLinesThatHaveSomething() {
        val days = listOf(day(0, Metric.STUDIED to 200.0, Metric.SLEEP to 370.0, Metric.STEPS to 5000.0, Metric.CALLS to 0.0))
        val text = RecapMath.headline(RecapMath.forDay(days, d0), { m, v -> if (m == Metric.STEPS) v.toInt().toString() else "${v.toInt()}m" })
        assertEquals("Studied 200m · Sleep 370m · Steps 5000", text)
    }
}
