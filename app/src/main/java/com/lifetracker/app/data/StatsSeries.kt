package com.lifetracker.app.data

import java.time.LocalDate

/** How wide a stretch the Stats tab looks at. */
enum class StatsScope(val label: String) { Day("Day"), Week("Week"), Month("Month"), Year("Year"), All("All") }

/** What the numbers are about: money out, money in, or in minus out. */
enum class StatsType(val label: String) { Expense("Expense"), Income("Income"), Balance("Balance") }

/** One column of the trend chart. */
class StatsPoint(val start: LocalDate, val label: String, val value: Double)

/** The arithmetic of the Stats tab, free of Android so it can be tested. */
object StatsSeries {
    fun period(scope: StatsScope): Period? = when (scope) {
        StatsScope.Day -> Period.Day
        StatsScope.Week -> Period.Week
        StatsScope.Month -> Period.Month
        StatsScope.Year -> Period.Year
        StatsScope.All -> null
    }

    private fun valueOf(spent: Double, income: Double, type: StatsType): Double = when (type) {
        StatsType.Expense -> spent
        StatsType.Income -> income
        StatsType.Balance -> income - spent
    }

    /** The total for the whole stretch. */
    fun total(entries: List<MoneyEntryEntity>, type: StatsType): Double {
        val t = MoneyStats.totals(entries)
        return valueOf(t.spent, t.income, type)
    }

    /** How many entries make up [total]. Balance counts both kinds. */
    fun count(entries: List<MoneyEntryEntity>, type: StatsType): Int = when (type) {
        StatsType.Expense -> entries.count(MoneyStats::countsAgainstAllowance)
        StatsType.Income -> entries.count { it.kind == KIND_INCOME }
        StatsType.Balance -> entries.count { it.kind == KIND_INCOME || MoneyStats.countsAgainstAllowance(it) }
    }

    /**
     * The columns: a day each for Week and Month, a month each for Year, a year each for All. Columns still to come are
     * left out, so an average is not dragged down by them. Day has none.
     */
    fun points(scope: StatsScope, anchor: LocalDate, entries: List<MoneyEntryEntity>, type: StatsType, today: LocalDate): List<StatsPoint> {
        return when (scope) {
            StatsScope.Day -> emptyList()
            StatsScope.Week, StatsScope.Month, StatsScope.Year -> {
                val period = period(scope)!!
                MoneyViews.buckets(period, anchor, entries)
                    .filter { !it.start.isAfter(today) }
                    .map { b ->
                        val label = if (scope == StatsScope.Year) "${b.start.monthValue}M" else "%02d.%02d".format(b.start.monthValue, b.start.dayOfMonth)
                        StatsPoint(b.start, label, valueOf(b.spent, b.income, type))
                    }
            }
            StatsScope.All -> {
                val years = entries.mapNotNull { runCatching { LocalDate.parse(it.date).year }.getOrNull() }
                if (years.isEmpty()) return emptyList()
                (years.min()..maxOf(years.max(), today.year)).filter { it <= today.year }.map { y ->
                    val list = entries.filter { it.date.startsWith("$y-") }
                    val t = MoneyStats.totals(list)
                    StatsPoint(LocalDate.of(y, 1, 1), y.toString(), valueOf(t.spent, t.income, type))
                }
            }
        }
    }

    /** The mean of the columns; empty ones count as zero. */
    fun average(points: List<StatsPoint>): Double = if (points.isEmpty()) 0.0 else points.sumOf { it.value } / points.size

    /** The bottom and top of the chart's scale, with room above and below. Never the same number twice. */
    fun yRange(values: List<Double>, mean: Double): Pair<Double, Double> {
        val low = minOf(0.0, values.minOrNull() ?: 0.0)
        val high = maxOf(0.0, values.maxOrNull() ?: 0.0)
        val lo = minOf(low, mean) * 1.13
        var hi = maxOf(high, mean) * 1.15
        if (hi == lo) hi = lo + 1
        return lo to hi
    }

    /**
     * Spending (or income) rolled up to main categories: a sub-category counts toward its parent. Each row is the
     * main category's id, its total, and its sub-categories with theirs; biggest first.
     */
    class Family(val id: String, val total: Double, val children: List<Pair<String, Double>>)

    fun families(entries: List<MoneyEntryEntity>, kind: Int, categories: List<MoneyCategoryEntity>): List<Family> {
        val parentOf = categories.associate { it.id to it.parentId }
        return MoneyStats.byCategory(entries, kind)
            .groupBy { (id, _) -> parentOf[id]?.takeIf { it.isNotEmpty() } ?: id }
            .map { (main, rows) ->
                Family(
                    id = main,
                    total = rows.sumOf { it.second },
                    children = rows.filter { it.first != main }.sortedByDescending { it.second },
                )
            }
            .sortedByDescending { it.total }
    }
}
