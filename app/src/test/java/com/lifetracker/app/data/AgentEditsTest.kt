package com.lifetracker.app.data

import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AgentEditsTest {
    private val today = LocalDate.parse("2026-12-07")

    private fun args(json: String) = JSONObject(json)

    @Test
    fun coloursAcceptWordsAndHex() {
        assertEquals(0xFFE0463AL, AgentEdits.colorOf("Red"))
        assertEquals(0xFF738078L, AgentEdits.colorOf("gray"))
        assertEquals(0xFF112233L, AgentEdits.colorOf("#112233"))
        assertNull(AgentEdits.colorOf("not a colour"))
        assertNull(AgentEdits.colorOf(""))
        assertNull(AgentEdits.colorOf("#12345"))
    }

    @Test
    fun aFoodGoalKeepsTheNumbersNotMentioned() {
        val base = listOf(FoodGoalEntity("2026-11-01", 2000.0, 250.0, 60.0, 90.0), FoodGoalEntity("2026-12-20", 1500.0, 1.0, 1.0, 1.0))
        val g = AgentEdits.goalFrom(base, args("""{"protein":120}"""), today)
        assertEquals("2026-12-07", g.date)
        assertEquals(2000.0, g.kcal, 0.0)
        assertEquals(120.0, g.protein, 0.0)
        assertEquals(250.0, g.carbs, 0.0)
        assertEquals(60.0, g.fat, 0.0)
    }

    @Test
    fun aFirstFoodGoalNeedsCalories() {
        try {
            AgentEdits.goalFrom(emptyList(), args("""{"protein":120}"""), today)
            fail("expected an error")
        } catch (e: AgentException) {
            assertTrue(e.message!!.contains("calorie"))
        }
        assertEquals(1800.0, AgentEdits.goalFrom(emptyList(), args("""{"kcal":1800}"""), today).kcal, 0.0)
    }

    @Test
    fun silliFoodGoalsAreRefused() {
        listOf("""{"kcal":50}""", """{"kcal":99999}""", """{"kcal":2000,"fat":-5}""").forEach { json ->
            try {
                AgentEdits.goalFrom(emptyList(), args(json), today)
                fail("expected an error for $json")
            } catch (e: AgentException) {
                assertTrue(e.message!!.isNotEmpty())
            }
        }
    }

    @Test
    fun everyNewToolIsKnownAndLabelled() {
        AgentEdits.TOOLS.forEach { tool ->
            assertTrue("$tool is not a tool", tool in AgentRules.TOOL_NAMES)
            assertTrue("$tool has no label", AgentRules.describe(tool, JSONObject()) != tool)
        }
    }

    @Test
    fun onlyTheWeightDeleteIsRed() {
        assertTrue(AgentRules.isDestructive("weight_delete"))
        assertFalse(AgentRules.isDestructive("habit_edit"))
        assertFalse(AgentRules.isDestructive("activity_archive"))
    }

    @Test
    fun newToolsBelongToTheirAreas() {
        assertEquals(AgentArea.HABITS, AgentVisibility.areaOf("habit_edit"))
        assertEquals(AgentArea.HABITS, AgentVisibility.areaOf("habit_note_add"))
        assertEquals(AgentArea.FOOD, AgentVisibility.areaOf("food_edit"))
        assertEquals(AgentArea.FOOD, AgentVisibility.areaOf("water_goal_set"))
        assertEquals(AgentArea.FOOD, AgentVisibility.areaOf("weight_log"))
        assertEquals(AgentArea.FOOD, AgentVisibility.areaOf("supplement_taken"))
        assertEquals(AgentArea.TIMELINE, AgentVisibility.areaOf("activity_edit"))
        assertEquals(AgentArea.TIMELINE, AgentVisibility.areaOf("activity_archive"))
        assertEquals(AgentArea.MONEY, AgentVisibility.areaOf("money_entry_move"))
    }

    @Test
    fun mealEditsAndMovesCanBeUndone() {
        assertTrue("food_edit" in AgentUndo.MEAL_TOOLS)
        assertTrue("money_entry_move" in AgentUndo.MONEY_ENTRY_TOOLS)
    }

    @Test
    fun aWeighInIsRemembered() {
        val b = AgentUndo.Builder()
        b.weight("2026-12-07", WeightEntity("2026-12-07", 71.5))
        b.weight("2026-12-06", null)
        val o = JSONObject(b.build())
        val list = o.getJSONArray("wt")
        assertEquals(2, list.length())
        assertEquals(71.5, list.getJSONObject(0).getDouble("kg"), 0.0)
        assertFalse(list.getJSONObject(1).has("kg"))
    }

    @Test
    fun theModelsNewToolsAreParsed() {
        val turn = AgentRules.parse(
            """{"reply":"ok","actions":[{"tool":"habit_edit","args":{"habit":"Pushups","target":30},"summary":"x"},{"tool":"weight_log","args":{"kg":71.2},"summary":"y"}]}""",
            { "id" },
        )
        assertEquals(listOf("habit_edit", "weight_log"), turn.actions.map { it.tool })
        assertTrue(turn.dropped.isEmpty())
    }

    @Test
    fun thePromptListsTheNewTools() {
        val p = AgentRules.prompt("snap", emptyList(), "hi", "2026-12-07", "Mon 10:00", false)
        listOf("habit_edit", "food_edit", "food_goal_set", "weight_log", "activity_edit", "money_entry_move", "money_account_reorder").forEach {
            assertTrue("$it missing from the prompt", p.contains("- $it "))
        }
    }

    @Test
    fun theFoodAndTimelineLookupsListRefs() {
        val meal = MealEntity("abcdef123", "2026-12-06", 750, "lunch", "Roti", 100.0, 300.0, 10.0, 5.0, 4.0, "t", "")
        val food = AgentLookups.foodReport(listOf(meal), "2026-12-01", "2026-12-07")
        assertTrue(food, food.contains("#abcdef 2026-12-06 12:30 lunch Roti"))
        val timeline = AgentLookups.timelineReport(listOf(EntryEntity(57, "2026-12-06", 600, 720, "Study", "Maths", "")), { it }, "2026-12-01", "2026-12-07")
        assertTrue(timeline, timeline.contains("#t57 2026-12-06 10:00-12:00 Study: Maths"))
    }
}
