package com.lifetracker.app.data

import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The numbers behind the Recap: one day (or one week) of studying, phone, sleep, steps, spending, food and calls, each set
 * against what is usual for you (the 7 days before). No Android in here, so it can be tested.
 */
object RecapMath {
    /** What the recap counts. [goodWhenLower]: more of it is not a win (phone time, spending). */
    enum class Metric(val label: String, val goodWhenLower: Boolean) {
        STUDIED("Studied", false),
        PHONE("Phone", true),
        SLEEP("Sleep", false),
        STEPS("Steps", false),
        SPENT("Spent", true),
        FOOD("Food", false),
        CALLS("Calls", false),
    }

    /** One day. A metric that is missing has no data that day (no steps reading, nothing logged), which is not the same as 0. */
    class Day(val date: LocalDate, val values: Map<Metric, Double> = emptyMap())

    /**
     * One row of the recap. [value] is for the day, or the daily average of the days that had data for a week.
     * [usual] is the same for the 7 days before; [change] is the difference in percent, null when it cannot be said.
     */
    class Line(val metric: Metric, val value: Double?, val usual: Double?, val change: Int?, val daily: List<Double?>)

    /** Within this many percent of usual counts as "about the same". */
    const val SAME_PERCENT = 5

    const val USUAL_DAYS = 7

    /** The average of [metric] over the days that had data, or null when none did. */
    fun average(days: List<Day>, metric: Metric): Double? =
        days.mapNotNull { it.values[metric] }.takeIf { it.isNotEmpty() }?.average()

    /** The usual figure: the average over the [USUAL_DAYS] days before [from], looking only at days that had data. */
    fun usual(days: List<Day>, metric: Metric, from: LocalDate): Double? =
        average(days.filter { !it.date.isBefore(from.minusDays(USUAL_DAYS.toLong())) && it.date.isBefore(from) }, metric)

    /** Percent above (positive) or below usual. Null when either side is missing or usual is zero. Within [SAME_PERCENT] gives 0. */
    fun change(value: Double?, usual: Double?): Int? {
        if (value == null || usual == null || usual <= 0.0) return null
        val pct = ((value - usual) / usual * 100.0).roundToInt()
        return if (abs(pct) < SAME_PERCENT) 0 else pct
    }

    /** The recap of one [date]. The little chart shows the 7 days up to and including it. */
    fun forDay(days: List<Day>, date: LocalDate): List<Line> = Metric.entries.map { m ->
        val value = days.firstOrNull { it.date == date }?.values?.get(m)
        val usual = usual(days, m, date)
        Line(m, value, usual, change(value, usual), (0..6).map { i -> days.firstOrNull { it.date == date.minusDays((6 - i).toLong()) }?.values?.get(m) })
    }

    /** The recap of the 7 days ending on [last]: each metric as a daily average, with one number per day for the little chart. */
    fun forWeek(days: List<Day>, last: LocalDate): List<Line> {
        val first = last.minusDays(6)
        val week = days.filter { !it.date.isBefore(first) && !it.date.isAfter(last) }
        return Metric.entries.map { m ->
            val value = average(week, m)
            val usual = usual(days, m, first)
            Line(m, value, usual, change(value, usual), (0..6).map { i -> days.firstOrNull { it.date == first.plusDays(i.toLong()) }?.values?.get(m) })
        }
    }

    /** Whether a change is good news: up for the things you want more of, down for phone time and spending. Null when level. */
    fun isGood(line: Line): Boolean? {
        val c = line.change ?: return null
        if (c == 0) return null
        return if (line.metric.goodWhenLower) c < 0 else c > 0
    }

    /** The best and the worst move against usual (largest change in the good and in the bad direction), when there is one. */
    fun highlights(lines: List<Line>): Pair<Line?, Line?> {
        val moved = lines.filter { isGood(it) != null }
        val best = moved.filter { isGood(it) == true }.maxByOrNull { abs(it.change ?: 0) }
        val worst = moved.filter { isGood(it) == false }.maxByOrNull { abs(it.change ?: 0) }
        return best to worst
    }

    /** "Studied 3h 20m · Slept 6h 10m": the first few lines that have a value, in words. Money and counts go through [text]. */
    fun headline(lines: List<Line>, text: (Metric, Double) -> String, max: Int = 3): String =
        lines.filter { it.value != null && it.value > 0.0 }.take(max).joinToString(" · ") { it.metric.label + " " + text(it.metric, it.value!!) }

    /** "+40% vs usual", "−20% vs usual", "about usual", or "" when there is nothing to compare with. */
    fun changeText(line: Line): String {
        val c = line.change ?: return ""
        return when {
            c == 0 -> "about usual"
            c > 0 -> "+$c% vs usual"
            else -> "−${-c}% vs usual"
        }
    }
}
