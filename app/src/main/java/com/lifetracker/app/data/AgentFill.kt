package com.lifetracker.app.data

import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * Filling a habit from the Timeline ("I forgot to log my sleep: take it from the Timeline where the habit has nothing"): the app adds up
 * the time of an activity per day and writes it into the habit, so the numbers never pass through the AI. Pure, so it can be tested.
 */
object AgentFill {
    /** The most days one fill may cover. */
    const val MAX_DAYS = 62

    /** What to multiply minutes by to get the habit's unit (hours or minutes), or null when the habit counts something else. */
    fun factor(unitLabel: String): Double? {
        val u = unitLabel.trim().lowercase(Locale.ROOT)
        return when {
            u.startsWith("min") -> 1.0
            u.startsWith("hour") || u == "h" || u == "hr" || u == "hrs" -> 1.0 / 60.0
            else -> null
        }
    }

    /**
     * The total per day to write: the time of the [entries] (an activity's Timeline entries with an end) added up per date, times [factor],
     * for the days the habit has nothing yet (or all of them when [onlyMissing] is false). Sorted by date; days with no time are left out.
     */
    fun plan(entries: List<EntryEntity>, have: Map<String, Double>, factor: Double, onlyMissing: Boolean): List<Pair<String, Double>> {
        val minutes = HashMap<String, Int>()
        for (e in entries) {
            val end = e.endMinute ?: continue
            if (end > e.startMinute) minutes[e.date] = (minutes[e.date] ?: 0) + (end - e.startMinute)
        }
        return minutes.entries.filter { !onlyMissing || (have[it.key] ?: 0.0) <= 0.0 }
            .map { it.key to round(it.value * factor, factor) }
            .filter { it.second > 0.0 }
            .sortedBy { it.first }
    }

    private fun round(v: Double, factor: Double): Double = if (factor == 1.0) Math.round(v).toDouble() else Math.round(v * 100) / 100.0

    /** Checks the dates of a fill; throws an [AgentException] saying what is wrong. */
    fun checkRange(from: LocalDate, to: LocalDate, today: LocalDate) {
        if (to.isAfter(today)) throw AgentException("$to has not come yet.")
        if (from.isAfter(to)) throw AgentException("The start ($from) is after the end ($to).")
        if (java.time.temporal.ChronoUnit.DAYS.between(from, to) + 1 > MAX_DAYS) throw AgentException("That is more than $MAX_DAYS days. Do it in parts.")
    }

    /** The card line: what is filled, from what, and the first days. */
    fun line(habit: String, activity: String, days: List<Pair<String, Double>>): String {
        fun d(s: String) = LocalDate.parse(s).let { "${it.dayOfMonth} ${it.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)}" }
        val shown = days.take(6).joinToString(", ") { (date, v) -> "${d(date)} ${AgentAnalysis.fmt(v)}" }
        return "Fill $habit from Timeline $activity for ${days.size} day${if (days.size == 1) "" else "s"}: $shown" + if (days.size > 6) ", and ${days.size - 6} more" else ""
    }
}
