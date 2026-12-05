package com.lifetracker.app.data

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Test

class MoneyCalendarTest {
    private fun entry(date: String, kind: Int, amount: Double) = MoneyEntryEntity(
        id = date + kind + amount, date = date, kind = kind, categoryId = "c", name = "x", amount = amount,
        note = "", itemId = "", source = 0, paidBy = "",
    )

    @Test fun shortAmounts() {
        assertEquals("86", MoneyCalendar.short(86.4))
        assertEquals("999", MoneyCalendar.short(999.0))
        assertEquals("1.2k", MoneyCalendar.short(1234.0))
        assertEquals("1k", MoneyCalendar.short(1000.0))
        assertEquals("12k", MoneyCalendar.short(12_345.0))
        assertEquals("125k", MoneyCalendar.short(125_000.0))
        assertEquals("1.5M", MoneyCalendar.short(1_500_000.0))
        assertEquals("86", MoneyCalendar.short(-86.0))
    }

    @Test fun gridStartsOnMondayAndFillsWeeks() {
        // December 2026 starts on a Tuesday and has 31 days: 1 leading day + 31 = 32 -> 5 weeks.
        val days = MoneyCalendar.grid(YearMonth.of(2026, 12))
        assertEquals(35, days.size)
        assertEquals(LocalDate.of(2026, 11, 30), days.first())
        assertEquals(LocalDate.of(2027, 1, 3), days.last())
        // February 2027 starts on a Monday with 28 days: exactly 4 weeks.
        val feb = MoneyCalendar.grid(YearMonth.of(2027, 2))
        assertEquals(28, feb.size)
        assertEquals(LocalDate.of(2027, 2, 1), feb.first())
    }

    @Test fun perDaySumsExpenseAndIncomeAndSkipsTransfers() {
        val m = MoneyCalendar.perDay(
            listOf(
                entry("2026-12-01", KIND_EXPENSE, 10.0),
                entry("2026-12-01", KIND_EXPENSE, 5.0),
                entry("2026-12-01", KIND_INCOME, 100.0),
                entry("2026-12-02", KIND_TRANSFER, 50.0),
            ),
        )
        assertEquals(15.0 to 100.0, m["2026-12-01"])
        assertEquals(null, m["2026-12-02"])
    }

    @Test fun recentSearchesKeepNewestFirstWithoutRepeats() {
        var r = emptyList<String>()
        r = MoneyCalendar.remember(r, " tea ")
        r = MoneyCalendar.remember(r, "bus")
        r = MoneyCalendar.remember(r, "TEA")
        assertEquals(listOf("TEA", "bus"), r)
        assertEquals(r, MoneyCalendar.remember(r, "   "))
        val many = (1..12).fold(emptyList<String>()) { acc, i -> MoneyCalendar.remember(acc, "q$i") }
        assertEquals(10, many.size)
        assertEquals("q12", many.first())
    }
}
