package com.lifetracker.app.data

import java.time.LocalDate

/** How a budget is going, which only decides its colour. */
enum class BudgetTone { Normal, Warning, Danger, Exceeded }

/** One budget with what has been spent against it this month. */
data class BudgetUsage(
    val budget: MoneyBudgetEntity,
    val used: Double,
) {
    val remaining: Double get() = budget.amount - used

    /** Used over budgeted. Not capped, so it can pass 1. */
    val rate: Double get() = if (budget.amount > 0) maxOf(used / budget.amount, 0.0) else 0.0

    val tone: BudgetTone get() = MoneyBudgets.tone(rate)
}

/** Everything the Budget page and Home need for one month. */
data class BudgetOverview(
    val total: BudgetUsage?,
    /** Category budgets, the most used first. */
    val categories: List<BudgetUsage>,
    val start: LocalDate,
    /** The first day after the month (the month is [start], [end)). */
    val end: LocalDate,
    /** Days left including today. */
    val daysRemaining: Int,
    /** What is left of the total budget, spread over the days left (never below 0). */
    val dailyAvailable: Double,
)

/** BeeCount's budget rules: one monthly total budget and one monthly budget per main category. */
object MoneyBudgets {
    /** The budget month that holds [today]: it starts on [startDay] (1 to 28) and ends the day before the next start. Returns [start, end). */
    fun period(today: LocalDate, startDay: Int): Pair<LocalDate, LocalDate> {
        val day = startDay.coerceIn(1, 28)
        val label = if (today.dayOfMonth >= day) today.withDayOfMonth(1) else today.withDayOfMonth(1).minusMonths(1)
        val start = label.withDayOfMonth(day)
        return start to start.plusMonths(1)
    }

    fun tone(rate: Double): BudgetTone = when {
        rate >= 1.0 -> BudgetTone.Exceeded
        rate >= 0.9 -> BudgetTone.Danger
        rate >= 0.7 -> BudgetTone.Warning
        else -> BudgetTone.Normal
    }

    /**
     * What counts against a budget: your own expenses in the month that are not flagged "no budget". A category budget
     * counts its own category and the sub-categories under it.
     */
    fun used(budget: MoneyBudgetEntity, entries: List<MoneyEntryEntity>, categories: List<MoneyCategoryEntity>, start: LocalDate, end: LocalDate): Double {
        val from = start.toString()
        val to = end.toString()
        val ids: Set<String>? =
            if (budget.categoryId.isEmpty()) null
            else setOf(budget.categoryId) + categories.filter { it.parentId == budget.categoryId }.map { it.id }
        return entries.asSequence()
            .filter { it.kind == KIND_EXPENSE && !it.excludeFromBudget && MoneyStats.countsAgainstAllowance(it) }
            .filter { it.date >= from && it.date < to }
            .filter { ids == null || it.categoryId in ids }
            .sumOf { it.amount }
    }

    fun overview(
        budgets: List<MoneyBudgetEntity>,
        entries: List<MoneyEntryEntity>,
        categories: List<MoneyCategoryEntity>,
        today: LocalDate,
        startDay: Int,
    ): BudgetOverview {
        val (start, end) = period(today, startDay)
        fun usage(b: MoneyBudgetEntity) = BudgetUsage(b, used(b, entries, categories, start, end))
        val total = budgets.firstOrNull { it.categoryId.isEmpty() }?.let(::usage)
        val cats = budgets
            .filter { it.categoryId.isNotEmpty() && categories.any { c -> c.id == it.categoryId } }
            .map(::usage)
            .sortedByDescending { it.rate }
        val days = java.time.temporal.ChronoUnit.DAYS.between(today, end).toInt().coerceAtLeast(0)
        val daily = if (total != null && days > 0) maxOf(total.remaining / days, 0.0) else 0.0
        return BudgetOverview(total, cats, start, end, days, daily)
    }
}
