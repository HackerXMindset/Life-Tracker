package com.lifetracker.app.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentFindTest {
    private val names = MoneyNames({ if (it == "p") "Pocket money" else if (it == "g") "Gift" else "Food" }, { "" }, { if (it == "bank") "Bank" else null })

    private fun entry(id: String, kind: Int, cat: String, person: String, amount: Double, tags: String = "", date: String = "2026-11-29", name: String = "x") =
        MoneyEntryEntity(id = id, date = date, kind = kind, categoryId = cat, name = name, amount = amount, note = "", itemId = "", person = person, tags = tags)

    private val rows = listOf(
        entry("1", KIND_INCOME, "p", "Haris bhai", 2000.0),
        entry("2", KIND_INCOME, "p", "nanu", 500.0),
        entry("3", KIND_INCOME, "p", "", 100.0),
        entry("4", KIND_EXPENSE, "f", "", 80.0, tags = "trip,food"),
        entry("5", KIND_INCOME, "g", "MOMO", 700.0, date = "2026-10-02"),
    )

    private fun find(f: EntryFilter) = rows.filter { f.matches(it, names) }.map { it.id }

    @Test fun incomeFromAnyPersonExceptOnePerson() {
        assertEquals(listOf("1", "5"), find(EntryFilter(kind = "income", person = "any", notPerson = listOf("nanu"))))
    }

    @Test fun aPersonIsFoundByPartOfTheName() {
        assertEquals(listOf("1"), find(EntryFilter(person = "haris")))
        assertEquals(listOf("2"), find(EntryFilter(person = "NANU")))
    }

    @Test fun categoryTagAmountAndDatesNarrowTheSearch() {
        assertEquals(listOf("1", "2", "3"), find(EntryFilter(category = "pocket money")))
        assertEquals(listOf("4"), find(EntryFilter(tag = "#trip")))
        assertEquals(listOf("1", "5"), find(EntryFilter(min = 600.0)))
        assertEquals(listOf("5"), find(EntryFilter(to = "2026-10-31")))
        assertEquals(listOf("1", "2", "3", "4"), find(EntryFilter(from = "2026-11-01")))
    }

    @Test fun wordsMustAllBeFound() {
        assertEquals(listOf("1"), find(EntryFilter(query = "haris pocket")))
        assertTrue(find(EntryFilter(query = "haris gift")).isEmpty())
        assertEquals(listOf("2"), find(EntryFilter(query = "500")))
    }

    @Test fun anEmptyFilterIsNotConstrained() {
        assertFalse(EntryFilter().constrained)
        assertFalse(EntryFilter(query = " ").constrained)
        assertTrue(EntryFilter(kind = "income").constrained)
        assertTrue(EntryFilter(from = "2026-01-01").constrained)
    }

    @Test fun filterReadsItselfFromTheModelsJson() {
        val f = EntryFilter.fromJson(JSONObject("""{"kind":"income","person":"any","not_person":"nanu, ashi","min":"50"}"""))
        assertEquals(listOf("nanu", "ashi"), f.notPerson)
        assertEquals(50.0, f.min!!, 0.0)
        assertEquals("income · from anyone · except nanu, ashi · from 50", f.describe())
        assertEquals("all entries", EntryFilter().describe())
        assertNull(EntryFilter.fromJson(null).min)
    }

    @Test fun datesAreShortAndShowTheYearOnlyWhenDifferent() {
        val today = java.time.LocalDate.of(2026, 12, 7)
        assertEquals("29 Nov", EntryFilter.shortDate("2026-11-29", today))
        assertEquals("2 Oct 2025", EntryFilter.shortDate("2025-10-02", today))
    }

    @Test fun bulkChangeOnlyTouchesWhatItCanAndKeepsTheRest() {
        val changes = AgentBulk.Changes(
            categoryId = "g", categoryKind = KIND_INCOME, categoryName = "Gift", person = null, accountId = null, accountName = "",
            tagsAdd = listOf("gift"), tagsRemove = emptyList(), exclude = null, note = null,
        )
        val income = rows[0]
        val after = changes.apply(income)
        assertEquals("g", after.categoryId)
        assertEquals("gift", after.tags)
        assertEquals(rows[3].copy(tags = "trip,food,gift"), changes.apply(rows[3]).copy(categoryId = rows[3].categoryId))
        assertEquals(rows[3].categoryId, changes.apply(rows[3]).categoryId)
        assertEquals("category to Gift, add tag gift", changes.describe())
    }

    @Test fun bulkChangeCanRemoveTagsAndClearAPerson() {
        val changes = AgentBulk.Changes(null, null, "", "", null, "", emptyList(), listOf("TRIP"), null, null)
        val after = changes.apply(entry("9", KIND_INCOME, "p", "Ali", 10.0, tags = "trip,food"))
        assertEquals("food", after.tags)
        assertEquals("", after.person)
    }

    @Test fun undoRowsSurviveBeingWrittenDown() {
        val e = MoneyEntryEntity(
            id = "i", date = "2026-11-29", kind = KIND_EXPENSE, categoryId = "c", name = "Tea", amount = 20.5, note = "n", itemId = "it", source = SOURCE_OTHER,
            paidBy = "Ali", person = "", accountId = "a", toAccountId = "b", tags = "t1,t2", excludeFromBudget = true, ledgerId = "L",
        )
        assertEquals(e, AgentUndo.entryFrom(AgentUndo.entryJson(e)))
        val m = MealEntity("m", "2026-11-29", 600, "lunch", "Roti", 120.0, 300.0, 50.0, 8.0, 9.0, "ai", "raw", "a:roti", 1.0, 2.0, 3.0, 4.0, 5.0, 6.0, 7.0, "1,2", "x")
        assertEquals(m, AgentUndo.mealFrom(AgentUndo.mealJson(m)))
        val t = EntryEntity(7, "2026-11-29", 600, null, "study", "Read", "")
        assertEquals(t, AgentUndo.timelineFrom(AgentUndo.timelineJson(t)))
        val c = CompletionEntity("h", "2026-11-29", 2.0, 600, "480,600", "a,b")
        assertEquals(c, AgentUndo.completionFrom(AgentUndo.completionJson(c)))
    }

    @Test fun undoBuilderWritesNothingWhenNothingChanged() {
        assertEquals("", AgentUndo.Builder().build())
        val b = AgentUndo.Builder()
        b.delEntries(listOf("x"))
        assertTrue("\"de\"" in b.build())
    }

    @Test fun promisesWithoutActionsAreSpotted() {
        assertTrue(AgentRules.promises("I need to find the entries. Let me look them up."))
        assertTrue(AgentRules.promises("I'll change the category to Gift."))
        assertFalse(AgentRules.promises("Which entry do you mean?"))
        assertFalse(AgentRules.promises("You have 5 people."))
        assertFalse(AgentRules.promises(""))
    }

    @Test fun repeatsAreDroppedAndTooManyActionsAreCut() {
        val one = """{"tool":"water_add","args":{"ml":250}}"""
        val twice = AgentRules.parse("""{"reply":"ok","actions":[$one,$one]}""") { "id" + System.nanoTime() }
        assertEquals(1, twice.actions.size)
        val many = (1..AgentRules.MAX_ACTIONS + 5).joinToString(",") { """{"tool":"water_add","args":{"ml":$it}}""" }
        val cut = AgentRules.parse("""{"reply":"ok","actions":[$many]}""") { "id" + System.nanoTime() }
        assertEquals(AgentRules.MAX_ACTIONS, cut.actions.size)
        assertTrue("first ${AgentRules.MAX_ACTIONS} actions" in cut.reply)
    }

    @Test fun bulkToolsAreKnownAndDeleteIsRed() {
        assertTrue("money_bulk_edit" in AgentRules.TOOL_NAMES && "money_bulk_delete" in AgentRules.TOOL_NAMES)
        assertTrue(AgentRules.isDestructive("money_bulk_delete"))
        assertFalse(AgentRules.isDestructive("money_bulk_edit"))
    }

    @Test fun anUndoneCardIsNotUndoableAgain() {
        val a = AgentAction("1", "money_add", JSONObject(), "s", AgentAction.DONE, "ok", "{\"de\":[\"x\"]}")
        assertTrue(a.undoable)
        assertFalse(a.copy(status = AgentAction.UNDONE).undoable)
        assertFalse(a.copy(undo = "").undoable)
        val back = AgentRules.fromJson(AgentRules.toJson(listOf(ChatMessage("m", false, "t", 1L, actions = listOf(a)))))
        assertEquals(a.undo, back.single().actions.single().undo)
    }
}
