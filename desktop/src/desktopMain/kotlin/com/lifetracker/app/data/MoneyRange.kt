package com.lifetracker.app.data

import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** The stretch of time the Money screen shows. */
enum class RangeMode(val label: String) {
    All("All time"),
    Last7("Last 7 days"),
    Last30("Last 30 days"),
    ThisMonth("This month"),
    ThisYear("This year"),
    Custom("From – to"),
}

/** A chosen range. [from] and [to] only matter for [RangeMode.Custom]. */
data class RangeChoice(val mode: RangeMode = RangeMode.All, val from: LocalDate? = null, val to: LocalDate? = null)

object MoneyRange {
    /** First and last day of the range, both included; null means no limit on that side. */
    fun bounds(choice: RangeChoice, today: LocalDate): Pair<LocalDate?, LocalDate?> = when (choice.mode) {
        RangeMode.All -> null to null
        RangeMode.Last7 -> today.minusDays(6) to today
        RangeMode.Last30 -> today.minusDays(29) to today
        RangeMode.ThisMonth -> today.withDayOfMonth(1) to today
        RangeMode.ThisYear -> today.withDayOfYear(1) to today
        RangeMode.Custom -> {
            val a = choice.from
            val b = choice.to
            if (a != null && b != null && a.isAfter(b)) b to a else a to b
        }
    }

    /** Whether an entry dated [isoDate] (yyyy-MM-dd) falls inside the bounds. */
    fun contains(isoDate: String, low: LocalDate?, high: LocalDate?): Boolean =
        (low == null || isoDate >= low.toString()) && (high == null || isoDate <= high.toString())

    private val SHORT = DateTimeFormatter.ofPattern("d MMM yyyy")

    fun label(choice: RangeChoice): String {
        if (choice.mode != RangeMode.Custom) return choice.mode.label
        val (a, b) = bounds(choice, LocalDate.now())
        return when {
            a != null && b != null -> a.format(SHORT) + " – " + b.format(SHORT)
            a != null -> "From " + a.format(SHORT)
            b != null -> "Until " + b.format(SHORT)
            else -> RangeMode.All.label
        }
    }

    fun parse(mode: String, from: String, to: String): RangeChoice = RangeChoice(
        mode = RangeMode.entries.firstOrNull { it.name == mode } ?: RangeMode.All,
        from = runCatching { LocalDate.parse(from) }.getOrNull(),
        to = runCatching { LocalDate.parse(to) }.getOrNull(),
    )
}
