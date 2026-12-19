package com.lifetracker.app.data

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** How many workouts, and how long, this week against last week (weeks start on Monday). */
object WorkoutWeeks {
    class Week(val count: Int, val minutes: Int)

    class Summary(val thisWeek: Week, val lastWeek: Week)

    private fun weekStart(day: LocalDate): LocalDate = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    fun summary(workouts: List<HcMetrics.Workout>, today: LocalDate, zone: ZoneId): Summary {
        val start = weekStart(today)
        val last = start.minusWeeks(1)
        fun week(from: LocalDate): Week {
            val to = from.plusWeeks(1)
            val inside = workouts.filter {
                val d = Instant.ofEpochMilli(it.startMs).atZone(zone).toLocalDate()
                !d.isBefore(from) && d.isBefore(to)
            }
            return Week(inside.size, inside.sumOf { ((it.endMs - it.startMs) / 60_000L).toInt() })
        }
        return Summary(week(start), week(last))
    }

    private fun line(w: Week) = if (w.count == 0) "no workouts" else "${w.count} workout${if (w.count == 1) "" else "s"}, ${HcMetrics.duration(w.minutes.toDouble())}"

    /** Null when neither week has a workout. */
    fun text(s: Summary): String? {
        if (s.thisWeek.count == 0 && s.lastWeek.count == 0) return null
        return "This week: ${line(s.thisWeek)}. Last week: ${line(s.lastWeek)}."
    }
}
