package com.lifetracker.app.timeline

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** A run of focused time: where it began and ended, and how much of that was focus. */
data class Stretch(val startMs: Long, val endMs: Long, val focusMs: Long)

/** One bar of the trend: the day (or the first day of the week) and its time. */
data class Bar(val from: LocalDate, val ms: Long)

data class Stats(
    val totalMs: Long,
    val daysUsed: Int,
    val programs: List<Total>,
    val sites: List<Total>,
    val categories: List<Pair<Category, Long>>,
    val longestFocus: Stretch?,
    val bars: List<Bar>,
    val weekly: Boolean,
) {
    /** An average over the days with anything recorded, so days the PC was off do not drag it down. */
    val perDayMs: Long get() = if (daysUsed == 0) 0 else totalMs / daysUsed
}

/** The sums of the Stats page, apart from the screen so they can be tested. */
object StatsMath {
    /** What counts as focus. */
    val FOCUS = setOf("Work", "Study", "Reading", "Creative")

    /** A break no longer than this (something else, or away) does not end a focus stretch. */
    const val BREAK_MS = 5 * 60_000L

    /** The longest range shown, so a mistyped year cannot ask for thousands of days. */
    const val MAX_DAYS = 366L

    /** Above this many days the trend shows weeks. */
    private const val DAILY_UP_TO = 45

    /** Every date from [from] to [to], both included, at most [MAX_DAYS] of them counted back from [to]. */
    fun dates(from: LocalDate, to: LocalDate): List<LocalDate> {
        if (from.isAfter(to)) return emptyList()
        val first = maxOf(from, to.minusDays(MAX_DAYS - 1))
        return (0L..ChronoUnit.DAYS.between(first, to)).map { first.plusDays(it) }
    }

    /** The range of the same length that ends the day before [from]. */
    fun before(from: LocalDate, to: LocalDate): Pair<LocalDate, LocalDate> {
        val days = ChronoUnit.DAYS.between(from, to) + 1
        return from.minusDays(days) to from.minusDays(1)
    }

    /** [days] in date order, each with its periods as the person sees them. */
    fun build(days: List<Pair<LocalDate, List<Segment>>>, rules: CategoryRules): Stats {
        val all = days.flatMap { it.second }
        val perDay = days.map { (date, list) -> Bar(date, DayView.totalMs(list)) }
        val weekly = days.size > DAILY_UP_TO
        return Stats(
            totalMs = DayView.totalMs(all),
            daysUsed = perDay.count { it.ms > 0 },
            programs = DayView.programTotals(all),
            sites = DayView.siteTotals(all),
            categories = categoryTotals(all, rules),
            longestFocus = longestFocus(all, rules),
            bars = if (weekly) perDay.chunked(7).map { week -> Bar(week.first().from, week.sumOf { it.ms }) } else perDay,
            weekly = weekly,
        )
    }

    fun longestFocus(segments: List<Segment>, rules: CategoryRules): Stretch? {
        var best: Stretch? = null
        var run: Stretch? = null
        for (s in segments.sortedBy { it.startMs }) {
            if (rules.of(s).id !in FOCUS) continue
            val current = run
            run = if (current != null && s.startMs - current.endMs <= BREAK_MS) {
                Stretch(current.startMs, s.endMs, current.focusMs + s.durationMs)
            } else {
                Stretch(s.startMs, s.endMs, s.durationMs)
            }
            if (run.focusMs > (best?.focusMs ?: 0)) best = run
        }
        return best
    }

    /** How much more (or less) than [before], in percent. Null when there is nothing to compare with. */
    fun change(now: Long, before: Long): Int? = if (before <= 0) null else Math.round((now - before) * 100.0 / before).toInt()
}
