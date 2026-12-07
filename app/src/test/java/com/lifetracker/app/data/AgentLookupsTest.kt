package com.lifetracker.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentLookupsTest {
    private fun money(date: String, kind: Int, cat: String, name: String, amount: Double) =
        MoneyEntryEntity(id = date + name, date = date, kind = kind, categoryId = cat, name = name, amount = amount, note = "", itemId = "")

    @Test fun badLookupsAreDropped() {
        assertNotNull(AgentLookups.clean(AgentLookup("Money", "2026-01-01", "2026-03-31")))
        assertNull(AgentLookups.clean(AgentLookup("weather", "2026-01-01", "2026-03-31")))
        assertNull(AgentLookups.clean(AgentLookup("money", "2026-04-01", "2026-03-31")))
        assertNull(AgentLookups.clean(AgentLookup("money", "yesterday", "today")))
        assertNull(AgentLookups.clean(AgentLookup("money", "2020-01-01", "2026-03-31")))
    }

    @Test fun answerWithLookupIsParsed() {
        val turn = AgentRules.parse("""{"reply":"","actions":[],"lookup":[{"what":"money","from":"2026-10-01","to":"2026-10-31"},{"what":"nope","from":"a","to":"b"}]}""") { "id" }
        assertEquals(listOf(AgentLookup("money", "2026-10-01", "2026-10-31")), turn.lookups)
        assertTrue(turn.actions.isEmpty())
    }

    @Test fun moneyReportAddsUpByMonthAndCategory() {
        val rows = listOf(
            money("2026-10-03", KIND_EXPENSE, "f", "Lunch", 100.0),
            money("2026-10-20", KIND_EXPENSE, "f", "Dinner", 300.0),
            money("2026-11-02", KIND_EXPENSE, "t", "Bus", 50.0),
            money("2026-11-05", KIND_INCOME, "s", "Pay", 5000.0),
            money("2026-11-06", KIND_TRANSFER, "", "Move", 999.0),
            money("2026-09-01", KIND_EXPENSE, "f", "Outside", 7.0),
        )
        val text = AgentLookups.moneyReport(rows, { if (it == "f") "Food" else "Travel" }, "2026-10-01", "2026-11-30")
        assertTrue(text, "spent 450 in 3 entries, earned 5000 in 1" in text)
        assertTrue(text, "2026-10 400 / 0" in text && "2026-11 50 / 5000" in text)
        assertTrue(text, "Food 400, Travel 50" in text)
        assertTrue("Outside" !in text && "Move" !in text)
        assertTrue("no entries" in AgentLookups.moneyReport(emptyList(), { it }, "2026-10-01", "2026-10-31"))
    }

    @Test fun timelineReportCountsHoursPerActivity() {
        val rows = listOf(
            EntryEntity(1, "2026-10-01", 600, 720, "Study", "A", ""),
            EntryEntity(2, "2026-10-01", 800, 860, "Study", "B", ""),
            EntryEntity(3, "2026-10-02", 600, 660, "Gym", "C", ""),
            EntryEntity(4, "2026-10-02", 900, null, "Gym", "moment", ""),
        )
        val text = AgentLookups.timelineReport(rows, { it }, "2026-10-01", "2026-10-31")
        assertTrue(text, "4 entries on 2 days" in text)
        assertTrue(text, "Study 3 h (1.5 h a logged day)" in text)
        assertTrue(text, "Gym 1 h" in text)
    }

    @Test fun foodReportAveragesPerLoggedDay() {
        fun meal(date: String, name: String, kcal: Double) = MealEntity("$date$name", date, 600, "lunch", name, 100.0, kcal, 10.0, 5.0, 4.0, "t", "")
        val text = AgentLookups.foodReport(listOf(meal("2026-10-01", "Roti", 300.0), meal("2026-10-01", "Dal", 100.0), meal("2026-10-02", "Roti", 200.0)), "2026-10-01", "2026-10-31")
        assertTrue(text, "3 meals on 2 logged days" in text)
        assertTrue(text, "300 kcal" in text)
        assertTrue(text, "Roti x2" in text)
    }

    @Test fun habitReportCountsDaysWithAnyCheck() {
        val done = listOf(
            CompletionEntity("w", "2026-10-01", 3.0, null), CompletionEntity("w", "2026-10-02", 5.0, null),
            CompletionEntity("w", "2026-10-03", 0.0, null), CompletionEntity("r", "2026-10-02", 1.0, null),
            CompletionEntity("r", "2026-11-02", 1.0, null),
        )
        val text = AgentLookups.habitReport(listOf("Water" to "w", "Read" to "r"), done, "2026-10-01", "2026-10-31")
        assertTrue(text, "31 days" in text)
        assertTrue(text, "Water: 2 days, total 8" in text)
        assertTrue(text, "Read: 1 days, total 1" in text)
    }

    @Test fun anAnswerWithDataStillAsksOnlyOnce() {
        val prompt = AgentRules.prompt("x", emptyList(), "q", "2026-12-06", "Sun 10:00", false, "MONEY 2026-10-01 to 2026-10-31: no entries.")
        assertTrue("do not ask for another lookup" in prompt && "no entries" in prompt)
        assertTrue("lookup" in AgentRules.prompt("x", emptyList(), "q", "2026-12-06", "Sun 10:00", false))
    }

    private val names = MoneyNames({ if (it == "m") "Other" else "Food" }, { "" }, { null })

    @Test fun entriesComeWithRefsAndCanBeSearched() {
        val rows = listOf(
            money("2026-11-20", KIND_EXPENSE, "m", "Missing money", 500.0),
            money("2026-11-21", KIND_EXPENSE, "f", "Lunch", 120.0),
            money("2026-08-01", KIND_EXPENSE, "f", "Old lunch", 90.0),
        )
        val all = AgentLookups.entriesReport(rows, names, EntryFilter(from = "2026-10-01", to = "2026-12-06"))
        assertTrue(all, "2 found" in all && "Old lunch" !in all)
        val hit = AgentLookups.entriesReport(rows, names, EntryFilter(from = "2026-10-01", to = "2026-12-06", query = "missing"))
        assertTrue(hit, "500 Missing money [Other]" in hit && "Lunch" !in hit && hit.contains("#"))
        val byAmount = AgentLookups.entriesReport(rows, names, EntryFilter(query = "120"))
        assertTrue(byAmount, "Lunch" in byAmount && "Missing" !in byAmount)
        assertTrue("none" in AgentLookups.entriesReport(rows, names, EntryFilter(query = "zzz")))
    }

    @Test fun anEntriesSearchWithoutDatesLooksAtAllTime() {
        val cleaned = AgentLookups.clean(AgentLookup("entries", "", "", " missing ", EntryFilter(person = "any")), java.time.LocalDate.of(2026, 12, 7))!!
        assertEquals("2000-01-01", cleaned.from)
        assertEquals("2026-12-07", cleaned.to)
        assertEquals("missing", cleaned.query)
        assertEquals("any", cleaned.filter.person)
    }

    @Test fun anEntriesLookupCarriesItsFilters() {
        val turn = AgentRules.parse("""{"reply":"","actions":[],"lookup":[{"what":"entries","kind":"income","person":"any","not_person":["nanu"],"min":100}]}""") { "id" }
        val f = turn.lookups.single().filter
        assertEquals("income", f.kind)
        assertEquals("any", f.person)
        assertEquals(listOf("nanu"), f.notPerson)
        assertEquals(100.0, f.min!!, 0.0)
    }
}
