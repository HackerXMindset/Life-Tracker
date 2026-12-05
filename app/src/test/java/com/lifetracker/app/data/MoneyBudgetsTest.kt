package com.lifetracker.app.data

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class MoneyBudgetsTest {
    private fun cat(id: String, parent: String = "") = MoneyCategoryEntity(id, id, 0xFF000000, KIND_EXPENSE, 0, false, "", parent)
    private fun spend(date: String, category: String, amount: Double, source: Int = SOURCE_MINE, exclude: Boolean = false) = MoneyEntryEntity(
        id = date + category + amount, date = date, kind = KIND_EXPENSE, categoryId = category, name = "x", amount = amount,
        note = "", itemId = "", source = source, excludeFromBudget = exclude,
    )
    private fun budget(category: String, amount: Double) = MoneyBudgetEntity("b$category", category, amount, 0)

    @Test fun periodFollowsStartDay() {
        assertEquals(LocalDate.of(2026, 12, 1) to LocalDate.of(2027, 1, 1), MoneyBudgets.period(LocalDate.of(2026, 12, 5), 1))
        assertEquals(LocalDate.of(2026, 11, 25) to LocalDate.of(2026, 12, 25), MoneyBudgets.period(LocalDate.of(2026, 12, 5), 25))
        assertEquals(LocalDate.of(2026, 12, 25) to LocalDate.of(2027, 1, 25), MoneyBudgets.period(LocalDate.of(2026, 12, 25), 25))
        // A start day past 28 is clamped to 28.
        assertEquals(LocalDate.of(2026, 11, 28) to LocalDate.of(2026, 12, 28), MoneyBudgets.period(LocalDate.of(2026, 12, 5), 99))
    }

    @Test fun tonesChangeAtSeventyNinetyAndHundred() {
        assertEquals(BudgetTone.Normal, MoneyBudgets.tone(0.69))
        assertEquals(BudgetTone.Warning, MoneyBudgets.tone(0.7))
        assertEquals(BudgetTone.Danger, MoneyBudgets.tone(0.9))
        assertEquals(BudgetTone.Exceeded, MoneyBudgets.tone(1.0))
    }

    @Test fun totalCountsOnlyYourOwnUnflaggedExpensesOfTheMonth() {
        val cats = listOf(cat("food"), cat("tea", "food"), cat("bus"))
        val entries = listOf(
            spend("2026-12-02", "food", 100.0),
            spend("2026-12-03", "tea", 50.0),
            spend("2026-12-04", "bus", 30.0, exclude = true),
            spend("2026-12-04", "bus", 20.0, source = SOURCE_OTHER),
            spend("2026-11-30", "bus", 999.0),
            spend("2027-01-01", "bus", 999.0),
        )
        val o = MoneyBudgets.overview(listOf(budget("", 1000.0), budget("food", 400.0)), entries, cats, LocalDate.of(2026, 12, 5), 1)
        assertEquals(150.0, o.total!!.used, 0.001)
        assertEquals(850.0, o.total!!.remaining, 0.001)
        // The food budget counts its sub-category too.
        assertEquals(150.0, o.categories.single().used, 0.001)
        assertEquals(0.375, o.categories.single().rate, 0.0001)
    }

    @Test fun dailyAvailableSpreadsWhatIsLeftOverTheDaysLeft() {
        val o = MoneyBudgets.overview(listOf(budget("", 3100.0)), emptyList(), emptyList(), LocalDate.of(2026, 12, 1), 1)
        assertEquals(31, o.daysRemaining)
        assertEquals(100.0, o.dailyAvailable, 0.001)
        val over = MoneyBudgets.overview(listOf(budget("", 10.0)), listOf(spend("2026-12-02", "x", 50.0)), emptyList(), LocalDate.of(2026, 12, 5), 1)
        assertEquals(0.0, over.dailyAvailable, 0.0)
        assertEquals(BudgetTone.Exceeded, over.total!!.tone)
    }

    @Test fun categoryBudgetsSortByRateAndSkipDeletedCategories() {
        val cats = listOf(cat("a"), cat("b"))
        val entries = listOf(spend("2026-12-02", "a", 10.0), spend("2026-12-02", "b", 90.0))
        val o = MoneyBudgets.overview(listOf(budget("a", 100.0), budget("b", 100.0), budget("gone", 100.0)), entries, cats, LocalDate.of(2026, 12, 5), 1)
        assertEquals(listOf("b", "a"), o.categories.map { it.budget.categoryId })
    }
}
