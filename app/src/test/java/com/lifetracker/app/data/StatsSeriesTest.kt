package com.lifetracker.app.data

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsSeriesTest {
    private fun e(kind: Int, category: String, amount: Double, date: String) = MoneyEntryEntity(
        id = date + category + amount, date = date, kind = kind, categoryId = category, name = category, amount = amount, note = "", itemId = "",
    )

    private val today = LocalDate.of(2026, 11, 12)

    @Test
    fun monthColumnsStopAtToday() {
        val list = listOf(e(KIND_EXPENSE, "a", 10.0, "2026-11-01"), e(KIND_EXPENSE, "a", 5.0, "2026-11-12"))
        val points = StatsSeries.points(StatsScope.Month, today, list, StatsType.Expense, today)
        assertEquals(12, points.size)
        assertEquals("11.01", points.first().label)
        assertEquals("11.12", points.last().label)
        assertEquals(10.0, points.first().value, 0.001)
    }

    @Test
    fun pastMonthIsWhole() {
        val points = StatsSeries.points(StatsScope.Month, LocalDate.of(2026, 10, 5), emptyList(), StatsType.Expense, today)
        assertEquals(31, points.size)
    }

    @Test
    fun yearColumnsAreMonthsUpToNow() {
        val list = listOf(e(KIND_INCOME, "i", 100.0, "2026-03-04"), e(KIND_EXPENSE, "a", 30.0, "2026-03-05"))
        val bal = StatsSeries.points(StatsScope.Year, today, list, StatsType.Balance, today)
        assertEquals(11, bal.size)
        assertEquals("3M", bal[2].label)
        assertEquals(70.0, bal[2].value, 0.001)
    }

    @Test
    fun allColumnsAreYears() {
        val list = listOf(e(KIND_EXPENSE, "a", 10.0, "2024-05-01"), e(KIND_EXPENSE, "a", 20.0, "2026-01-01"))
        val points = StatsSeries.points(StatsScope.All, today, list, StatsType.Expense, today)
        assertEquals(listOf("2024", "2025", "2026"), points.map { it.label })
        assertEquals(listOf(10.0, 0.0, 20.0), points.map { it.value })
        assertTrue(StatsSeries.points(StatsScope.All, today, emptyList(), StatsType.Expense, today).isEmpty())
    }

    @Test
    fun averageCountsEmptyColumns() {
        val list = listOf(e(KIND_EXPENSE, "a", 60.0, "2026-11-02"))
        val points = StatsSeries.points(StatsScope.Month, today, list, StatsType.Expense, today)
        assertEquals(5.0, StatsSeries.average(points), 0.001)
    }

    @Test
    fun totalsAndCountsByType() {
        val list = listOf(
            e(KIND_EXPENSE, "a", 10.0, "2026-11-01"),
            e(KIND_EXPENSE, "a", 5.0, "2026-11-02").copy(source = SOURCE_OTHER),
            e(KIND_INCOME, "i", 40.0, "2026-11-03"),
        )
        assertEquals(10.0, StatsSeries.total(list, StatsType.Expense), 0.001)
        assertEquals(40.0, StatsSeries.total(list, StatsType.Income), 0.001)
        assertEquals(30.0, StatsSeries.total(list, StatsType.Balance), 0.001)
        assertEquals(1, StatsSeries.count(list, StatsType.Expense))
        assertEquals(2, StatsSeries.count(list, StatsType.Balance))
    }

    @Test
    fun yRangeLeavesRoom() {
        val (lo, hi) = StatsSeries.yRange(listOf(0.0, 100.0), 50.0)
        assertEquals(0.0, lo, 0.001)
        assertEquals(115.0, hi, 0.001)
        val (lo2, hi2) = StatsSeries.yRange(listOf(-10.0, 20.0), 5.0)
        assertEquals(-11.3, lo2, 0.001)
        assertEquals(23.0, hi2, 0.001)
        val flat = StatsSeries.yRange(listOf(0.0, 0.0), 0.0)
        assertEquals(1.0, flat.second - flat.first, 0.001)
    }

    @Test
    fun familiesRollChildrenIntoParents() {
        val cats = listOf(
            MoneyCategoryEntity("food", "Food", 0L, KIND_EXPENSE, 0, false),
            MoneyCategoryEntity("cafe", "Cafe", 0L, KIND_EXPENSE, 1, false, parentId = "food"),
            MoneyCategoryEntity("bus", "Bus", 0L, KIND_EXPENSE, 2, false),
        )
        val list = listOf(
            e(KIND_EXPENSE, "food", 10.0, "2026-11-01"),
            e(KIND_EXPENSE, "cafe", 15.0, "2026-11-02"),
            e(KIND_EXPENSE, "bus", 20.0, "2026-11-03"),
        )
        val fam = StatsSeries.families(list, KIND_EXPENSE, cats)
        assertEquals(listOf("food", "bus"), fam.map { it.id })
        assertEquals(25.0, fam[0].total, 0.001)
        assertEquals(listOf("cafe"), fam[0].children.map { it.first })
    }
}
