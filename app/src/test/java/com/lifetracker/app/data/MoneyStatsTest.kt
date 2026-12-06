package com.lifetracker.app.data

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MoneyStatsTest {
    private fun entry(kind: Int, category: String, amount: Double, date: String = "2026-10-05") =
        MoneyEntryEntity(MoneyStats.newId(), date, kind, category, "x", amount, "", "")

    @Test
    fun totalsSeparateIncomeFromSpending() {
        val t = MoneyStats.totals(
            listOf(entry(KIND_INCOME, "i", 5000.0), entry(KIND_EXPENSE, "a", 120.5), entry(KIND_EXPENSE, "b", 79.5)),
        )
        assertEquals(5000.0, t.income, 0.001)
        assertEquals(200.0, t.spent, 0.001)
        assertEquals(4800.0, t.net, 0.001)
    }

    @Test
    fun totalBalanceIsEverythingYouLoggedPlusWhatYouStartedWith() {
        val all = listOf(
            entry(KIND_INCOME, "i", 4000.0, "2026-11-01"), entry(KIND_EXPENSE, "a", 1000.0, "2026-11-10"),
            // Paid by someone else and not-sure entries take nothing from your balance.
            entry(KIND_EXPENSE, "b", 500.0, "2026-11-12").copy(source = SOURCE_OTHER),
            entry(KIND_EXPENSE, "c", 300.0, "2026-11-13").copy(source = SOURCE_UNSURE),
            entry(KIND_EXPENSE, "d", 55.0, "2026-12-01"),
        )
        val totals = MoneyStats.totals(all)
        assertEquals(1055.0, totals.spent, 0.001)
        assertEquals(2945.0, MoneyStats.balance(0.0, totals), 0.001)
        assertEquals(4445.0, MoneyStats.balance(1500.0, totals), 0.001)
        assertEquals(0.0, MoneyStats.balance(0.0, MoneyStats.totals(emptyList())), 0.001)
    }

    @Test
    fun overspendingMakesTheBalanceAMinus() {
        val all = listOf(entry(KIND_INCOME, "i", 100.0, "2026-10-01"), entry(KIND_EXPENSE, "a", 250.0, "2026-10-02"))
        assertEquals(-150.0, MoneyStats.balance(0.0, MoneyStats.totals(all)), 0.001)
    }

    @Test
    fun searchFindsAnEntryByNameCategoryNoteWhoPaidOrAmount() {
        val e = entry(KIND_EXPENSE, "x-food", 349.0, "2026-11-26").copy(name = "Zomato", note = "with friends", paidBy = "Maa", source = SOURCE_OTHER)
        assertTrue(MoneyStats.matches(e, "Food", ""))
        assertTrue(MoneyStats.matches(e, "Food", "zom"))
        assertTrue(MoneyStats.matches(e, "Food", "FOOD"))
        assertTrue(MoneyStats.matches(e, "Food", "friends"))
        assertTrue(MoneyStats.matches(e, "Food", "maa"))
        assertTrue(MoneyStats.matches(e, "Food", "349"))
        assertFalse(MoneyStats.matches(e, "Food", "swiggy"))
    }

    @Test
    fun categoriesAreBiggestFirst() {
        val rows = MoneyStats.byCategory(
            listOf(entry(KIND_EXPENSE, "food", 40.0), entry(KIND_EXPENSE, "rent", 8000.0), entry(KIND_EXPENSE, "food", 60.0), entry(KIND_INCOME, "pay", 1.0)),
            KIND_EXPENSE,
        )
        assertEquals(listOf("rent", "food"), rows.map { it.first })
        assertEquals(100.0, rows[1].second, 0.001)
    }

    @Test
    fun monthRangeCoversTheWholeMonth() {
        assertEquals("2026-10-01" to "2026-11-01", MoneyStats.range(YearMonth.of(2026, 10)))
        assertEquals("2026-12-01" to "2027-01-01", MoneyStats.range(YearMonth.of(2026, 12)))
    }

    @Test
    fun rupeesUseIndianGrouping() {
        assertEquals("₹0", MoneyStats.format(0.0, "₹"))
        assertEquals("₹999", MoneyStats.format(999.0, "₹"))
        assertEquals("₹1,000", MoneyStats.format(1000.0, "₹"))
        assertEquals("₹1,25,000", MoneyStats.format(125000.0, "₹"))
        assertEquals("₹12,34,567.50", MoneyStats.format(1234567.5, "₹"))
    }

    @Test
    fun otherCurrenciesUseThousands() {
        assertEquals("$125,000", MoneyStats.format(125000.0, "$"))
        assertEquals("-$40.25", MoneyStats.format(-40.25, "$"))
        assertEquals("€0.05", MoneyStats.format(0.05, "€"))
    }

    @Test
    fun ordinals() {
        assertEquals("1st", MoneyStats.ordinal(1))
        assertEquals("2nd", MoneyStats.ordinal(2))
        assertEquals("3rd", MoneyStats.ordinal(3))
        assertEquals("11th", MoneyStats.ordinal(11))
        assertEquals("22nd", MoneyStats.ordinal(22))
        assertEquals("31st", MoneyStats.ordinal(31))
    }

    // ---- monthly items

    private fun rent(day: Int = 5, start: String = "2026-08-01", end: String = "", last: String = "", archived: Boolean = false) =
        MoneyItemEntity("r", "Rent", KIND_EXPENSE, "x-bills", 8000.0, MoneyItemEntity.MONTHLY, day, start, end, last, archived, 0)

    @Test
    fun everyMonthSinceTheStartIsAdded() {
        val plan = Recurring.plan(rent(), LocalDate.of(2026, 10, 8))
        assertEquals(listOf("2026-08-05", "2026-09-05", "2026-10-05"), plan.entries.map { it.date })
        assertEquals("2026-10", plan.lastPosted)
        assertTrue(plan.entries.all { it.amount == 8000.0 && it.itemId == "r" })
    }

    @Test
    fun aChargeDayThatHasNotComeYetWaits() {
        val plan = Recurring.plan(rent(day = 20), LocalDate.of(2026, 10, 8))
        assertEquals(listOf("2026-08-20", "2026-09-20"), plan.entries.map { it.date })
        assertEquals("2026-09", plan.lastPosted)
    }

    @Test
    fun nothingIsAddedTwice() {
        val first = Recurring.plan(rent(), LocalDate.of(2026, 10, 8))
        val again = Recurring.plan(rent(last = first.lastPosted), LocalDate.of(2026, 10, 8))
        assertTrue(again.entries.isEmpty())
        // The next month, only that month is added.
        val next = Recurring.plan(rent(last = first.lastPosted), LocalDate.of(2026, 11, 6))
        assertEquals(listOf("2026-11-05"), next.entries.map { it.date })
        assertEquals("auto|r|2026-11", next.entries.single().id)
    }

    @Test
    fun aDeletedEntryDoesNotComeBack() {
        // lastPosted already covers October, so October is never planned again.
        val plan = Recurring.plan(rent(last = "2026-10"), LocalDate.of(2026, 10, 30))
        assertTrue(plan.entries.isEmpty())
    }

    @Test
    fun shortMonthsUseTheirLastDay() {
        val plan = Recurring.plan(rent(day = 31, start = "2026-01-01"), LocalDate.of(2026, 4, 30))
        assertEquals(listOf("2026-01-31", "2026-02-28", "2026-03-31", "2026-04-30"), plan.entries.map { it.date })
    }

    @Test
    fun startInTheMiddleOfAMonthSkipsAChargeThatAlreadyPassed() {
        val plan = Recurring.plan(rent(day = 5, start = "2026-10-08"), LocalDate.of(2026, 11, 10))
        assertEquals(listOf("2026-11-05"), plan.entries.map { it.date })
    }

    @Test
    fun endDateStopsIt() {
        val plan = Recurring.plan(rent(end = "2026-09-30"), LocalDate.of(2026, 12, 1))
        assertEquals(listOf("2026-08-05", "2026-09-05"), plan.entries.map { it.date })
    }

    @Test
    fun stoppedAndBrokenItemsAddNothing() {
        assertTrue(Recurring.plan(rent(archived = true), LocalDate.of(2026, 10, 8)).entries.isEmpty())
        assertTrue(Recurring.plan(rent(day = 0), LocalDate.of(2026, 10, 8)).entries.isEmpty())
        assertTrue(Recurring.plan(rent(start = "garbage"), LocalDate.of(2026, 10, 8)).entries.isEmpty())
        val often = rent().copy(type = MoneyItemEntity.OFTEN)
        assertTrue(Recurring.plan(often, LocalDate.of(2026, 10, 8)).entries.isEmpty())
    }

    @Test
    fun aStartInTheFutureWaits() {
        val plan = Recurring.plan(rent(start = "2026-12-01"), LocalDate.of(2026, 10, 8))
        assertTrue(plan.entries.isEmpty())
        assertEquals("", plan.lastPosted)
    }

    @Test
    fun anOldStartDoesNotAddThousandsOfEntries() {
        val plan = Recurring.plan(rent(start = "1990-01-01"), LocalDate.of(2026, 10, 8))
        assertTrue(plan.entries.size <= 120)
        assertEquals("2026-10", plan.lastPosted)
    }

    private fun withSource(kind: Int, amount: Double, source: Int, who: String = "") =
        MoneyEntryEntity(MoneyStats.newId(), "2026-10-05", kind, "c", "x", amount, "", "", source, who)

    @Test
    fun onlyYourOwnExpensesReduceWhatIsLeft() {
        val t = MoneyStats.totals(
            listOf(
                entry(KIND_INCOME, "pay", 5000.0),
                withSource(KIND_EXPENSE, 100.0, SOURCE_MINE),
                withSource(KIND_EXPENSE, 700.0, SOURCE_OTHER, "Maa"),
                withSource(KIND_EXPENSE, 50.0, SOURCE_UNSURE),
            ),
        )
        assertEquals(100.0, t.spent, 0.001)
        assertEquals(4900.0, t.net, 0.001)
        assertEquals(700.0, t.paidByOthers, 0.001)
        assertEquals(50.0, t.toDecide, 0.001)
    }

    @Test
    fun anOldEntryWithNoSourceIsYours() {
        assertTrue(MoneyStats.countsAgainstAllowance(entry(KIND_EXPENSE, "a", 10.0)))
        assertTrue(!MoneyStats.countsAgainstAllowance(entry(KIND_INCOME, "a", 10.0)))
    }

    @Test
    fun sourceNotes() {
        assertEquals("Paid by Maa", MoneyStats.sourceNote(SOURCE_OTHER, " Maa "))
        assertEquals("Someone else paid", MoneyStats.sourceNote(SOURCE_OTHER, ""))
        assertEquals("Not sure yet", MoneyStats.sourceNote(SOURCE_UNSURE, ""))
        assertEquals(null, MoneyStats.sourceNote(SOURCE_MINE, ""))
    }

    @Test
    fun sortingOrders() {
        val a = MoneyEntryEntity("a", "2026-10-01", KIND_EXPENSE, "c", "a", 300.0, "", "")
        val b = MoneyEntryEntity("b", "2026-10-03", KIND_EXPENSE, "c", "b", 10.0, "", "")
        val c = MoneyEntryEntity("c", "2026-10-02", KIND_EXPENSE, "c", "c", 99.0, "", "")
        val all = listOf(a, b, c)
        assertEquals(listOf("b", "c", "a"), MoneyStats.sorted(all, MoneyStats.Sort.Newest).map { it.id })
        assertEquals(listOf("a", "c", "b"), MoneyStats.sorted(all, MoneyStats.Sort.Oldest).map { it.id })
        assertEquals(listOf("a", "c", "b"), MoneyStats.sorted(all, MoneyStats.Sort.Biggest).map { it.id })
    }

    @Test
    fun monthlyItemsCarryWhoPays() {
        val rent = MoneyItemEntity(
            "r", "Rent", KIND_EXPENSE, "x-bills", 8000.0, MoneyItemEntity.MONTHLY, 5, "2026-09-01", "", "", false, 0,
            SOURCE_OTHER, "Papa",
        )
        val plan = Recurring.plan(rent, LocalDate.of(2026, 10, 10))
        assertTrue(plan.entries.isNotEmpty())
        assertTrue(plan.entries.all { it.source == SOURCE_OTHER && it.paidBy == "Papa" })
    }

    @Test
    fun amountsTypedInTheBox() {
        assertEquals(1250.5, MoneyStats.parseAmount(" 1,250.50 ")!!, 0.0001)
        assertEquals(null, MoneyStats.parseAmount("0"))
        assertEquals(null, MoneyStats.parseAmount("-5"))
        assertEquals(null, MoneyStats.parseAmount("abc"))
        assertEquals(null, MoneyStats.parseAmount(""))
    }

    @Test
    fun amountsShownInTheBox() {
        assertEquals("120", MoneyStats.amountText(120.0))
        assertEquals("12.5", MoneyStats.amountText(12.5))
    }

    @Test
    fun deductItFromWords() {
        assertEquals("My allowance", MoneyStats.sourceLabel(SOURCE_MINE))
        assertEquals("Someone else paid", MoneyStats.sourceLabel(SOURCE_OTHER))
        assertEquals("Not sure", MoneyStats.sourceLabel(SOURCE_UNSURE))
        assertTrue(MoneyStats.sourceHelp(SOURCE_UNSURE).contains("To decide"))
    }

    private fun who(kind: Int, amount: Double, person: String, source: Int = SOURCE_MINE, name: String = "x", date: String = "2026-10-05") =
        MoneyEntryEntity(MoneyStats.newId(), date, kind, "c", name, amount, "", "", source, "", person)

    @Test
    fun peopleTotalWhatTheyGaveAndWhatWasSpentOfIt() {
        val list = listOf(
            who(KIND_INCOME, 5000.0, "Max"),
            who(KIND_INCOME, 1000.0, "max"),
            who(KIND_EXPENSE, 700.0, "MAX"),
            who(KIND_EXPENSE, 300.0, "Max", source = SOURCE_OTHER),
            who(KIND_INCOME, 200.0, "Riya"),
            who(KIND_EXPENSE, 50.0, ""),
        )
        val people = MoneyStats.people(list)
        assertEquals(listOf("Max", "Riya"), people.map { it.name })
        assertEquals(6000.0, people[0].received, 0.001)
        assertEquals(700.0, people[0].spent, 0.001)
        assertEquals(5300.0, people[0].left, 0.001)
        assertEquals(200.0, people[1].left, 0.001)
        assertTrue(MoneyStats.samePerson(" max ", "MAX"))
    }

    @Test
    fun aSpentFromSomeonesMoneyStillComesOutOfTheBalance() {
        val list = listOf(who(KIND_INCOME, 1000.0, "Max"), who(KIND_EXPENSE, 400.0, "Max"))
        assertEquals(600.0, MoneyStats.balance(0.0, MoneyStats.totals(list)), 0.001)
    }

    @Test
    fun theLastCategoryForTheSameWordsIsRemembered() {
        val a = who(KIND_EXPENSE, 10.0, "", name = "Auto", date = "2026-11-01").copy(categoryId = "x-travel")
        val b = who(KIND_EXPENSE, 10.0, "", name = "auto", date = "2026-11-20").copy(categoryId = "x-other")
        assertEquals("x-other", MoneyStats.lastCategoryFor(listOf(a, b), " Auto ", KIND_EXPENSE))
        assertEquals(null, MoneyStats.lastCategoryFor(listOf(a, b), "Auto", KIND_INCOME))
        assertEquals(null, MoneyStats.lastCategoryFor(listOf(a, b), "", KIND_EXPENSE))
    }

    @Test
    fun timeRangesCoverTheRightDays() {
        val today = LocalDate.of(2026, 12, 2)
        assertEquals(null to null, MoneyRange.bounds(RangeChoice(), today))
        assertEquals(LocalDate.of(2026, 11, 26) to today, MoneyRange.bounds(RangeChoice(RangeMode.Last7), today))
        assertEquals(LocalDate.of(2026, 11, 3) to today, MoneyRange.bounds(RangeChoice(RangeMode.Last30), today))
        assertEquals(LocalDate.of(2026, 12, 1) to today, MoneyRange.bounds(RangeChoice(RangeMode.ThisMonth), today))
        assertEquals(LocalDate.of(2026, 1, 1) to today, MoneyRange.bounds(RangeChoice(RangeMode.ThisYear), today))
        val custom = RangeChoice(RangeMode.Custom, LocalDate.of(2026, 11, 30), LocalDate.of(2026, 11, 10))
        val (low, high) = MoneyRange.bounds(custom, today)
        assertEquals(LocalDate.of(2026, 11, 10), low)
        assertEquals(LocalDate.of(2026, 11, 30), high)
        assertTrue(MoneyRange.contains("2026-11-10", low, high))
        assertTrue(MoneyRange.contains("2026-11-30", low, high))
        assertFalse(MoneyRange.contains("2026-12-01", low, high))
        assertFalse(MoneyRange.contains("2026-11-09", low, high))
        assertTrue(MoneyRange.contains("1999-01-01", null, null))
    }

    @Test
    fun aSavedRangeComesBackAsItWas() {
        val back = MoneyRange.parse("Custom", "2026-11-10", "2026-11-30")
        assertEquals(RangeMode.Custom, back.mode)
        assertEquals(LocalDate.of(2026, 11, 10), back.from)
        assertEquals(RangeMode.All, MoneyRange.parse("nonsense", "", "").mode)
    }

    @Test
    fun twoDecimalsGroupsAndAlwaysShowsCents() {
        assertEquals("6,931.80", MoneyStats.twoDecimals(6931.8, "$"))
        assertEquals("1,25,000.00", MoneyStats.twoDecimals(125000.0, "₹"))
        assertEquals("0.00", MoneyStats.twoDecimals(0.0, "$"))
        assertEquals("5.50", MoneyStats.twoDecimals(-5.5, "$"))
    }

    @Test
    fun trimmedKeepsOnlyNeededDecimals() {
        assertEquals("302.5", MoneyStats.trimmed(302.5, "$"))
        assertEquals("135", MoneyStats.trimmed(135.0, "$"))
        assertEquals("1,234.56", MoneyStats.trimmed(1234.56, "$"))
    }

    @Test
    fun accountBalanceFollowsIncomeSpendingAndTransfers() {
        val cash = MoneyAccountEntity("cash", "Cash", "cash", 0L, 0, false, 100.0)
        val bank = MoneyAccountEntity("bank", "Bank", "bank", 0L, 1, false, 0.0)
        val list = listOf(
            entry(KIND_INCOME, "i", 50.0).copy(accountId = "cash"),
            entry(KIND_EXPENSE, "a", 30.0).copy(accountId = "cash"),
            entry(KIND_EXPENSE, "a", 99.0).copy(accountId = "bank"),
            entry(KIND_TRANSFER, "", 40.0).copy(accountId = "cash", toAccountId = "bank"),
            entry(KIND_EXPENSE, "a", 7.0),
        )
        assertEquals(80.0, MoneyStats.accountBalance(cash, list), 0.001)
        assertEquals(-59.0, MoneyStats.accountBalance(bank, list), 0.001)
    }

    @Test fun peopleAddedByHandShowUpWithNothingYet() {
        val entry = MoneyEntryEntity(id = "1", date = "2026-12-01", kind = KIND_INCOME, categoryId = "", name = "Gift", amount = 100.0, note = "", itemId = "", person = "Ali")
        val people = MoneyStats.people(listOf(entry), listOf("haris", "ALI", " "))
        assertEquals(listOf("Ali", "haris"), people.map { it.name })
        assertEquals(100.0, people[0].received, 0.0)
        assertEquals(0.0, people[1].received, 0.0)
    }
}
