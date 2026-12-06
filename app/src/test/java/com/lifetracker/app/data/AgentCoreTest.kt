package com.lifetracker.app.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentCoreTest {
    private var n = 0
    private fun id() = "a" + (++n)

    @Test fun readsReplyAndActions() {
        val text = """{"reply":"Logged.","actions":[{"tool":"water_add","args":{"ml":250},"summary":"Water 250 ml"},{"tool":"money_add","args":{"kind":"expense","amount":200,"category":"Food"},"summary":"Expense 200 · Tea"}]}"""
        val turn = AgentRules.parse(text, ::id)
        assertEquals("Logged.", turn.reply)
        assertEquals(listOf("water_add", "money_add"), turn.actions.map { it.tool })
        assertEquals(250, turn.actions[0].args.getInt("ml"))
        assertTrue(turn.actions.all { it.pending })
    }

    @Test fun readsAnswerInsideACodeFenceAndDropsUnknownTools() {
        val text = "```json\n{\"reply\":\"ok\",\"actions\":[{\"tool\":\"launch_rocket\",\"args\":{},\"summary\":\"x\"},{\"tool\":\"habit_check\",\"args\":{\"habit\":\"Read\"},\"summary\":\"Read\"}]}\n```"
        val turn = AgentRules.parse(text, ::id)
        assertEquals(listOf("habit_check"), turn.actions.map { it.tool })
        assertEquals(listOf("launch_rocket"), turn.dropped)
    }

    @Test fun plainTextAnswerIsShownAsWords() {
        val turn = AgentRules.parse("Sorry, I could not do that.", ::id)
        assertEquals("Sorry, I could not do that.", turn.reply)
        assertTrue(turn.actions.isEmpty())
    }

    @Test fun missingSummaryFallsBackToTheToolName() {
        val turn = AgentRules.parse("""{"reply":"","actions":[{"tool":"habit_undo","args":{"habit":"Water"}}]}""", ::id)
        assertEquals("Undo a habit check: habit Water", turn.actions.single().summary)
    }

    @Test fun onlyDeletesAreRed() {
        assertTrue(AgentRules.isDestructive("money_delete"))
        assertTrue(AgentRules.isDestructive("habit_delete"))
        assertFalse(AgentRules.isDestructive("money_add"))
        assertFalse(AgentRules.isDestructive("habit_undo"))
    }

    @Test fun everyToolHasADescriptionAndIsListedOnce() {
        assertEquals(AgentRules.TOOLS.size, AgentRules.TOOL_NAMES.size)
        assertTrue(AgentRules.TOOLS.all { it.second.isNotBlank() })
    }

    @Test fun questionsUseTheStrongModelAndLogsTheQuickOne() {
        assertTrue(AgentRules.needsStrong("How much did I spend on food this month?"))
        assertTrue(AgentRules.needsStrong("is mahine kitna kharcha hua"))
        assertTrue(AgentRules.needsStrong("spent 200 on tea", hasPhoto = true))
        assertTrue(AgentRules.needsStrong("give me a summary of my week"))
        assertFalse(AgentRules.needsStrong("I drank 1 glass water"))
        assertFalse(AgentRules.needsStrong("spent 200 on tea"))
        assertTrue(AgentRules.needsStrong("x".repeat(300)))
    }

    private data class Item(val name: String)

    @Test fun matchPrefersTheSameNameThenAClearNearOne() {
        val items = listOf(Item("Water"), Item("Water plants"), Item("Read"))
        assertEquals("Water", AgentRules.match(items, " water ") { it.name }?.name)
        assertEquals("Read", AgentRules.match(items, "reading") { it.name }?.name)
        assertEquals("Water plants", AgentRules.match(items, "plants") { it.name }?.name)
        assertNull(AgentRules.match(items, "gym") { it.name })
        assertNull(AgentRules.match(items, "") { it.name })
    }

    @Test fun refsNeedToBeUniquePrefixes() {
        val ids = listOf("abc123-1", "abc456-2", "zzz999-3")
        assertEquals("zzz999-3", AgentRules.byRef(ids, "#zzz999") { it })
        assertEquals("abc123-1", AgentRules.byRef(ids, "abc123") { it })
        assertNull(AgentRules.byRef(ids, "abc") { it })
        assertNull(AgentRules.byRef(ids, "ab") { it })
        assertEquals("abc123", AgentRules.shortRef("abc123-1"))
    }

    @Test fun theChatSurvivesTheFile() {
        val action = AgentAction("x1", "money_add", JSONObject("""{"amount":200}"""), "Expense 200", AgentAction.DONE, "Added")
        val messages = listOf(
            ChatMessage("m1", true, "spent 200 on tea", 1L, hasPhoto = true),
            ChatMessage("m2", false, "Logged.", 2L, actions = listOf(action)),
            ChatMessage("m3", false, "Bad key", 3L, error = true),
        )
        val back = AgentRules.fromJson(AgentRules.toJson(messages))
        assertEquals(3, back.size)
        assertTrue(back[0].fromUser && back[0].hasPhoto)
        assertEquals(AgentAction.DONE, back[1].actions.single().status)
        assertEquals(200, back[1].actions.single().args.getInt("amount"))
        assertTrue(back[2].error)
        assertTrue(AgentRules.fromJson("not json").isEmpty())
    }

    @Test fun thePromptCarriesTheDataTheTalkAndWhatWasNotApplied() {
        val history = listOf(
            ChatMessage("m1", true, "spent 20 on tea", 1L),
            ChatMessage("m2", false, "Here you go", 2L, actions = listOf(AgentAction("a", "money_add", JSONObject(), "Expense 20 · Tea"))),
        )
        val prompt = AgentRules.prompt("HABITS: Water", history, "make it 25", "2026-12-06", "Sun 04:33", false)
        assertTrue("HABITS: Water" in prompt)
        assertTrue("User: spent 20 on tea" in prompt)
        assertTrue("not applied yet] Expense 20 · Tea" in prompt)
        assertTrue("User now: make it 25" in prompt)
        assertTrue("2026-12-06" in prompt)
        assertTrue("money_add" in prompt && "habit_delete" in prompt)
    }

    private fun food() = PhotoFood(
        name = "Roti and dal", servingGrams = 300.0, kcal = 430.0, protein = 14.4, carbs = 70.2, fat = 9.0, fiber = 8.0, sugar = 3.0, sodiumMg = 600.0,
        sat = 2.0, mono = 3.0, poly = 1.0, drink = false, ingredients = emptyList(), weightGuessed = false, micro = mapOf("iron" to 4.5),
    )

    @Test fun foodNumbersSurviveTheAction() {
        val back = AgentFood.fromJson(JSONObject(AgentFood.toJson(food()).toString()))!!
        assertEquals("Roti and dal", back.name)
        assertEquals(300.0, back.servingGrams, 1e-9)
        assertEquals(430.0, back.kcal, 1e-9)
        assertEquals(4.5, back.micro["iron"]!!, 1e-9)
        assertNull(AgentFood.fromJson(JSONObject("""{"name":"","grams":100}""")))
        assertNull(AgentFood.fromJson(JSONObject("""{"name":"Tea"}""")))
    }

    @Test fun timesAreReadAsMinutes() {
        assertEquals(8 * 60 + 30, AgentFood.minuteOf("08:30"))
        assertEquals(0, AgentFood.minuteOf(" 0:00 "))
        assertNull(AgentFood.minuteOf("24:00"))
        assertNull(AgentFood.minuteOf("noon"))
        assertEquals("09:05", AgentFood.clock(9 * 60 + 5))
    }

    @Test fun theMealCardShowsTheCalories() {
        val today = AgentFood.summary(food(), "lunch", 13 * 60, "2026-12-06", "2026-12-06")
        assertEquals("Log Roti and dal · 430 kcal · P 14 g · C 70 g · F 9 g · lunch 13:00", today)
        assertTrue(AgentFood.summary(food(), "lunch", 13 * 60, "2026-12-05", "2026-12-06").endsWith("(2026-12-05)"))
    }

    @Test fun foodToolsAreKnownAndMealDeleteIsRed() {
        assertTrue("food_log" in AgentRules.TOOL_NAMES)
        assertTrue(AgentRules.isDestructive("food_delete"))
        assertFalse(AgentRules.isDestructive("food_log"))
    }

    @Test fun timelineRefsAreNumbers() {
        assertEquals(57L, AgentRules.timelineId("t57"))
        assertEquals(57L, AgentRules.timelineId("#t57"))
        assertEquals(8L, AgentRules.timelineId(" 8 "))
        assertNull(AgentRules.timelineId("t"))
        assertNull(AgentRules.timelineId("abc"))
        assertNull(AgentRules.timelineId("t0"))
    }

    @Test fun timelineToolsAreKnownAndOnlyDeleteIsRed() {
        listOf("timeline_add", "timeline_edit", "timeline_delete", "activity_add").forEach { assertTrue(it in AgentRules.TOOL_NAMES) }
        assertTrue(AgentRules.isDestructive("timeline_delete"))
        assertFalse(AgentRules.isDestructive("timeline_edit"))
    }

    @Test fun thePromptTellsTheModelAniListIsReadOnly() {
        val prompt = AgentRules.prompt("x", emptyList(), "hi", "2026-12-06", "Sun 04:33", false)
        assertTrue("read" in prompt && "Simkl" in prompt)
        assertTrue("timeline_add" in prompt)
    }

    @Test fun aChatIsNamedFromItsFirstMessage() {
        assertEquals("spent 200 on tea", AgentRules.titleFor("  spent 200 on   tea "))
        assertEquals("New chat", AgentRules.titleFor("(photo)"))
        assertEquals("New chat", AgentRules.titleFor("   "))
        val long = AgentRules.titleFor("how much did I spend on food and travel in October compared with September")
        assertTrue(long.length <= 32 && long.endsWith("…"))
    }

    @Test fun theChatListSurvivesTheFile() {
        val chats = listOf(ChatInfo("a", "Tea", 5L), ChatInfo("b", "New chat", 9L))
        assertEquals(chats, AgentRules.chatsFromJson(AgentRules.chatsToJson(chats)))
        assertTrue(AgentRules.chatsFromJson("nope").isEmpty())
    }

    @Test fun aCardWithoutASummaryIsDescribedFromItsArguments() {
        val turn = AgentRules.parse("""{"reply":"ok","actions":[{"tool":"money_edit","args":{"ref":"","amount":285}}]}""", ::id)
        assertEquals("Change a money entry: amount 285", turn.actions.single().summary)
        assertEquals("Delete a habit", AgentRules.describe("habit_delete", JSONObject()))
        assertEquals("mystery", AgentRules.describe("mystery", JSONObject()))
    }

    @Test fun thePromptForbidsClaimingDoneAndGuessingRefs() {
        val prompt = AgentRules.prompt("x", emptyList(), "q", "2026-12-06", "Sun 10:00", false)
        assertTrue("never say it is done" in prompt)
        assertTrue("empty ref" in prompt)
        assertTrue("Prefer a lookup" in prompt)
        val fix = AgentRules.prompt("x", emptyList(), "q", "2026-12-06", "Sun 10:00", false, "", "- money_edit {}: no entry")
        assertTrue("Problems with your last answer" in fix && "no entry" in fix)
        assertFalse("Problems with your last answer" in prompt)
    }

    @Test fun everyToolHasACardLabel() {
        AgentRules.TOOL_NAMES.forEach { tool ->
            assertTrue("$tool has no label", AgentRules.describe(tool, JSONObject()) != tool)
        }
    }

    @Test fun moneyManagementDeletesAreRed() {
        listOf(
            "money_person_delete", "money_ledger_delete", "money_account_delete", "money_category_delete", "money_category_unused_delete",
            "money_tag_delete", "money_tag_unused_delete", "money_budget_delete", "money_item_delete",
        ).forEach { assertTrue("$it should be red", AgentRules.isDestructive(it)) }
        listOf("money_person_add", "money_ledger_add", "money_ledger_switch", "money_category_merge", "money_item_log", "money_settings")
            .forEach { assertFalse("$it should not be red", AgentRules.isDestructive(it)) }
    }

    @Test fun readsAPersonAndALedgerAction() {
        val text = """{"reply":"ok","actions":[{"tool":"money_person_add","args":{"name":"Haris"},"summary":"Add person Haris"},{"tool":"money_ledger_add","args":{"name":"Trip"}}]}"""
        val turn = AgentRules.parse(text, ::id)
        assertEquals(listOf("money_person_add", "money_ledger_add"), turn.actions.map { it.tool })
        assertEquals("Make a money book: name Trip", turn.actions[1].summary)
    }
}
