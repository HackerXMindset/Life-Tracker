package com.lifetracker.app.ask

import com.lifetracker.app.data.ActivityDb
import com.lifetracker.app.data.EntryEntity
import com.lifetracker.app.data.HabitForm
import com.lifetracker.app.data.HabitStats
import com.lifetracker.app.data.KairosDatabase
import com.lifetracker.app.data.KairosDb
import com.lifetracker.app.data.PhotoFood
import com.lifetracker.app.food.FoodBoard
import com.lifetracker.app.habits.HabitBoard
import com.lifetracker.app.money.MoneyBoard
import com.lifetracker.app.plan.DayPlan
import com.lifetracker.app.timeline.DayLoader
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

class PcActionsTest {
    private val today = LocalDate.of(2026, 12, 20)
    private val clock = { today.atTime(18, 0) }
    private val read = PhotoFood(
        name = "Dal and rice", servingGrams = 300.0, kcal = 420.0, protein = 14.0, carbs = 70.0, fat = 8.0, fiber = 6.0, sugar = 2.0,
        sodiumMg = 300.0, sat = 1.0, mono = 1.0, poly = 1.0, drink = false, ingredients = emptyList(), weightGuessed = false,
        micro = emptyMap(), dbShare = 1.0,
    )

    private class World(val db: KairosDatabase, val actions: PcActions, val habits: HabitBoard, val data: AskData, val about: AboutStore)

    private fun withWorld(block: suspend World.() -> Unit) {
        val dir = File.createTempFile("acts", "").apply { delete(); mkdirs() }
        val db = KairosDb.open(File(dir, "kairos.db"))
        val activityDb = ActivityDb.open(File(dir, "activity.db"))
        try {
            val plan = DayPlan(db.entryDao(), db.planDao(), now = clock, activities = db.activityDao())
            val habits = HabitBoard(db.habitDao(), db.planDao(), now = clock)
            val about = AboutStore(File(dir, "about-you.json"))
            val actions = PcActions(
                db, plan, habits, FoodBoard(db.foodDao(), db.foodExtrasDao(), now = clock), MoneyBoard(db.moneyDao()) { today },
                readFood = { read }, today = { today }, about = about,
            )
            val data = AskData(db.entryDao(), db.planDao(), db.foodDao(), db.moneyDao(), db.habitDao(),
                DayLoader(activityDb.activityDao(), ZoneId.of("Asia/Kolkata")), db.activityDao())
            runBlocking {
                MoneyBoard(db.moneyDao()) { today }.start()
                World(db, actions, habits, data, about).block()
            }
        } finally {
            activityDb.close()
            db.close()
            dir.deleteRecursively()
        }
    }

    private fun ask(tool: String, args: String) = Proposed(tool, JSONObject(args))

    private fun scope(refs: Refs = Refs(), parts: Set<AskPart> = AskPart.entries.toSet()) = ActionScope(parts, refs, "", "₹")

    @Test
    fun aLogEntryIsAddedChangedDeletedAndEachCanBeUndone() = withWorld {
        val add = actions.prepare(ask("timeline_add", """{"activity":"study","title":"Polity","start":"9:00","end":"10:00"}"""), scope())
        assertEquals("Add to your log: Study “Polity”, 09:00–10:00, Today", add.summary)
        assertTrue(db.entryDao().all().isEmpty())
        val undoAdd = add.apply()
        assertEquals(1, db.entryDao().all().size)

        val refs = Refs()
        assertContains(data.write(setOf(AskPart.Log), today, 7, refs = refs), "Study: Polity #t1")
        val edit = actions.prepare(ask("timeline_edit", """{"ref":"#t1","end":"11:00"}"""), scope(refs))
        assertContains(edit.summary, "→")
        val undoEdit = edit.apply()
        assertEquals(660, db.entryDao().all().single().endMinute)
        undoEdit()
        assertEquals(600, db.entryDao().all().single().endMinute)

        val delete = actions.prepare(ask("timeline_delete", """{"ref":"t1"}"""), scope(refs))
        assertTrue(delete.destructive)
        val undoDelete = delete.apply()
        assertTrue(db.entryDao().all().isEmpty())
        undoDelete()
        assertEquals("Polity", db.entryDao().all().single().title)
        undoAdd()
        assertTrue(db.entryDao().all().isEmpty())
    }

    @Test
    fun anEntryChangedMeanwhileIsNotOverwritten() = withWorld {
        db.entryDao().insert(EntryEntity(date = today.toString(), startMinute = 60, endMinute = 120, category = "Study", title = "A", note = ""))
        val refs = Refs()
        data.write(setOf(AskPart.Log), today, 7, refs = refs)
        val edit = actions.prepare(ask("timeline_edit", """{"ref":"#t1","title":"B"}"""), scope(refs))
        db.entryDao().update(db.entryDao().all().single().copy(title = "typed by hand"))
        assertFailsWith<Refused> { edit.apply() }
        assertEquals("typed by hand", db.entryDao().all().single().title)
    }

    @Test
    fun todosAndNotes() = withWorld {
        val undo = actions.prepare(ask("todo_add", """{"text":"Call the bank","date":"2026-12-22","time":"17:00"}"""), scope()).apply()
        val refs = Refs()
        assertContains(data.write(setOf(AskPart.Log), today, 7, refs = refs), "To-do on 2026-12-22: Call the bank #d1")
        val done = actions.prepare(ask("todo_done", """{"ref":"#d1"}"""), scope(refs))
        val undoDone = done.apply()
        assertTrue(db.planDao().allTodos().single().done)
        undoDone()
        assertTrue(!db.planDao().allTodos().single().done)
        undo()
        assertTrue(db.planDao().allTodos().isEmpty())

        val undoNote = actions.prepare(ask("note_add", """{"text":"Slept well"}"""), scope()).apply()
        assertEquals(1, db.planDao().allNotes().count { it.deletedAt == 0L })
        undoNote()
        assertEquals(0, db.planDao().allNotes().count { it.deletedAt == 0L })
    }

    @Test
    fun habitsAreTickedAddedToAndMade() = withWorld {
        habits.save(HabitForm(name = "Read"), null)
        habits.save(HabitForm(name = "Water glasses", kind = HabitStats.KIND_COUNTED, target = 8.0, unitLabel = "glasses"), null)

        val tick = actions.prepare(ask("habit_check", """{"habit":"read"}"""), scope())
        assertEquals("Tick Read, Today", tick.summary)
        val undoTick = tick.apply()
        assertFailsWith<Refused> { actions.prepare(ask("habit_check", """{"habit":"Read"}"""), scope()) }
        undoTick()

        val more = actions.prepare(ask("habit_check", """{"habit":"water","amount":2}"""), scope())
        assertEquals("Water glasses: add 2 glasses, Today (0 → 2)", more.summary)
        more.apply()
        actions.prepare(ask("habit_set", """{"habit":"water","total":5}"""), scope()).apply()
        assertContains(data.write(setOf(AskPart.Habits), today, 7), "counted in glasses, goal 8, today 5")

        val make = actions.prepare(ask("habit_create", """{"name":"Push-ups","kind":"counted","target":20,"unit":"reps"}"""), scope())
        val undoMake = make.apply()
        assertTrue(db.habitDao().allHabits().any { it.name == "Push-ups" && it.deletedAt == 0L })
        undoMake()
        assertTrue(db.habitDao().allHabits().none { it.name == "Push-ups" && it.deletedAt == 0L })
        assertFailsWith<Refused> { actions.prepare(ask("habit_check", """{"habit":"read","date":"2026-12-21"}"""), scope()) }
    }

    @Test
    fun foodComesFromTheReaderAndWaterAndWeightAreKept() = withWorld {
        val meal = actions.prepare(ask("food_log", """{"text":"dal chawal","meal_type":"lunch"}"""), scope())
        assertEquals("Log Dal and rice: 300 g · 420 kcal · protein 14 g · lunch, Today · calories from the food database", meal.summary)
        meal.apply()
        val refs = Refs()
        data.write(setOf(AskPart.Food), today, 7, refs = refs)
        val delete = actions.prepare(ask("food_delete", """{"ref":"#f1"}"""), scope(refs))
        val undoDelete = delete.apply()
        assertTrue(db.foodDao().mealsBetweenOnce("2026-01-01", "2027-01-01").isEmpty())
        undoDelete()
        assertEquals(1, db.foodDao().mealsBetweenOnce("2026-01-01", "2027-01-01").size)

        val water = actions.prepare(ask("water_add", """{"ml":500}"""), scope()).apply()
        assertEquals(500, db.foodDao().water(today.toString())?.ml)
        water()
        assertEquals(0, db.foodDao().water(today.toString())?.ml)
        val weight = actions.prepare(ask("weight_log", """{"kg":70.5}"""), scope())
        assertEquals("Log weight 70.50 kg, Today", weight.summary)
        weight.apply()()
    }

    @Test
    fun moneyGoesThroughTheSameChecksAsTheForm() = withWorld {
        val add = actions.prepare(ask("money_add", """{"kind":"expense","amount":120,"name":"Tea","category":"food"}"""), scope())
        assertEquals("Money: add expense ₹120 “Tea” in Food, Today", add.summary)
        val undo = add.apply()
        assertEquals(120.0, db.moneyDao().allEntries().single().amount)

        val refs = Refs()
        data.write(setOf(AskPart.Money), today, 7, refs = refs)
        val edit = actions.prepare(ask("money_edit", """{"ref":"#m1","amount":150}"""), scope(refs))
        val undoEdit = edit.apply()
        assertEquals(150.0, db.moneyDao().allEntries().single().amount)
        undoEdit()
        val delete = actions.prepare(ask("money_delete", """{"ref":"#m1"}"""), scope(refs))
        assertTrue(delete.destructive)
        delete.apply()()
        undo()
        assertTrue(db.moneyDao().allEntries().isEmpty())

        assertFailsWith<Refused> { actions.prepare(ask("money_add", """{"amount":5,"category":"Nothing like it"}"""), scope()) }
        assertFailsWith<Refused> { actions.prepare(ask("money_add", """{"amount":-5,"category":"Food"}"""), scope()) }
    }

    @Test
    fun aNewCategoryCanBeUsedByTheEntryAfterIt() = withWorld {
        val scope = scope()
        val both = actions.prepareAll(
            listOf(
                ask("money_category_add", """{"name":"Snacks","kind":"expense"}"""),
                ask("money_add", """{"amount":30,"category":"Snacks"}"""),
            ),
            scope,
        )
        val category = assertNotNull(both[0].step)
        val entry = assertNotNull(both[1].step)
        assertFailsWith<Refused> { entry.apply() }
        category.apply()
        entry.apply()
        assertEquals(30.0, db.moneyDao().allEntries().single().amount)

        val budget = actions.prepare(ask("money_budget_set", """{"amount":5000}"""), scope)
        assertEquals("Money: set the monthly budget to ₹5000", budget.summary)
        budget.apply()()
        assertTrue(db.moneyDao().allBudgets().isEmpty())
    }

    @Test
    fun whatIsNotTickedOrNotKnownIsRefused() = withWorld {
        val checked = actions.prepareAll(
            listOf(ask("money_add", """{"amount":5,"category":"Food"}"""), ask("format_disk", "{}"), ask("todo_done", """{"ref":"#d9"}""")),
            scope(parts = setOf(AskPart.Log)),
        )
        checked.forEach { assertNull(it.step) }
        assertContains(checked[0].refusal.orEmpty(), "not ticked")
        assertContains(checked[1].refusal.orEmpty(), "cannot do here")
        assertContains(checked[2].refusal.orEmpty(), "not found")
    }

    @Test
    fun aFactIsRememberedOnlyWhenSavedAndCanBeForgotten() = withWorld {
        val add = actions.prepare(ask("about_add", """{"fact":"Nanu is my grandfather"}"""), scope(parts = setOf(AskPart.Log)))
        assertTrue(about.all().isEmpty())
        add.apply()
        val refs = Refs()
        assertContains(data.write(setOf(AskPart.Log), today, 7, refs = refs, about = about.all()), "Nanu is my grandfather #a1")
        val forget = actions.prepare(ask("about_forget", """{"ref":"#a1"}"""), scope(refs))
        assertTrue(forget.destructive)
        val undo = forget.apply()
        assertTrue(about.all().isEmpty())
        undo()
        assertEquals(1, about.all().size)
    }
}

