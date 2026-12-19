package com.lifetracker.app.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * Plain numbers about how a habit has gone, worked out from how each day looks on the calendar ([HabitRules.cell]).
 * Days that were paused, off, before the habit began, in the future, or are today and not done yet are left out.
 */
object HabitInsights {
    /** Fewest counted days a weekday needs before it can be called the best or the worst. */
    const val MIN_PER_WEEKDAY = 4

    class Rate(val done: Int, val counted: Int) {
        val percent: Int get() = if (counted == 0) 0 else Math.round(done * 100f / counted)
    }

    class Report(val last30: Rate, val last90: Rate, val best: DayOfWeek?, val worst: DayOfWeek?)

    private fun verdict(kind: DayKind): Boolean? = when (kind) {
        DayKind.DONE, DayKind.COVERED -> true
        DayKind.PARTIAL, DayKind.MISSED -> false
        else -> null
    }

    fun report(kindOn: (LocalDate) -> DayKind, today: LocalDate): Report {
        fun judged(day: LocalDate): Boolean? {
            val v = verdict(kindOn(day)) ?: return null
            // Today is not over: only count it once it is done.
            return if (day == today && !v) null else v
        }
        val doneBy = IntArray(8)
        val countedBy = IntArray(8)
        var d30 = 0
        var c30 = 0
        var d90 = 0
        var c90 = 0
        for (back in 0 until 90) {
            val day = today.minusDays(back.toLong())
            val v = judged(day) ?: continue
            c90++
            if (v) d90++
            if (back < 30) {
                c30++
                if (v) d30++
            }
            val w = day.dayOfWeek.value
            countedBy[w]++
            if (v) doneBy[w]++
        }
        val rated = (1..7).filter { countedBy[it] >= MIN_PER_WEEKDAY }.map { it to doneBy[it].toDouble() / countedBy[it] }
        val best = rated.maxByOrNull { it.second }
        val worst = rated.minByOrNull { it.second }
        // Only worth saying when the weekdays really differ.
        val differs = best != null && worst != null && best.second - worst.second >= 0.15
        return Report(
            Rate(d30, c30), Rate(d90, c90),
            if (differs) DayOfWeek.of(best!!.first) else null,
            if (differs) DayOfWeek.of(worst!!.first) else null,
        )
    }

    fun dayName(day: DayOfWeek): String = day.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
}
