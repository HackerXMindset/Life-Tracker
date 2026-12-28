package com.lifetracker.app.data

import java.time.LocalDate
import java.time.YearMonth

/** Small rules for the Search and Calendar pages. */
object MoneyCalendar {
    /** What shows under a day of the calendar: whole numbers up to 999, then 1.2k, 12k, 125k and 1.2M. */
    fun short(amount: Double): String {
        val a = Math.abs(amount)
        fun one(v: Double, unit: String): String {
            val r = Math.round(v * 10) / 10.0
            return (if (r % 1.0 == 0.0) r.toLong().toString() else r.toString()) + unit
        }
        return when {
            a < 1_000 -> Math.round(a).toString()
            a < 10_000 -> one(a / 1_000, "k")
            a < 1_000_000 -> Math.round(a / 1_000).toString() + "k"
            else -> one(a / 1_000_000, "M")
        }
    }

    /** The days to draw for [month], Monday first: leading days of the month before and trailing days of the next, whole weeks. */
    fun grid(month: YearMonth): List<LocalDate> {
        val first = month.atDay(1)
        val lead = first.dayOfWeek.value - 1
        val total = lead + month.lengthOfMonth()
        val weeks = (total + 6) / 7
        val start = first.minusDays(lead.toLong())
        return List(weeks * 7) { start.plusDays(it.toLong()) }
    }

    /** What was spent and what came in on each day (transfers are not counted), by ISO date. */
    fun perDay(entries: List<MoneyEntryEntity>): Map<String, Pair<Double, Double>> {
        val spent = HashMap<String, Double>()
        val income = HashMap<String, Double>()
        for (e in entries) when (e.kind) {
            KIND_EXPENSE -> spent[e.date] = (spent[e.date] ?: 0.0) + e.amount
            KIND_INCOME -> income[e.date] = (income[e.date] ?: 0.0) + e.amount
        }
        return (spent.keys + income.keys).associateWith { (spent[it] ?: 0.0) to (income[it] ?: 0.0) }
    }

    /** [query] put first in the list of recent searches (no repeats ignoring case, at most [max]). */
    fun remember(recent: List<String>, query: String, max: Int = 10): List<String> {
        val q = query.trim()
        if (q.isEmpty()) return recent
        return (listOf(q) + recent.filterNot { it.equals(q, ignoreCase = true) }).take(max)
    }
}
