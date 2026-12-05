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
        assertEquals("habit_undo", turn.actions.single().summary)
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
}
