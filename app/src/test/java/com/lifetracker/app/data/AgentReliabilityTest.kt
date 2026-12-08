package com.lifetracker.app.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentReliabilityTest {
    private val id = { "id" }

    // The exact slip seen on the phone: the closing quote of "total" is missing.
    private val garbled = """{"reply":"I've checked your timeline.","actions":[{"tool":"habit_set_many","args":{"habit":"Sleep","days":[{"date":"2026-12-06","total:2.5},{"date":"2026-12-03","total:2.33}]},"summary":"Log sleep"}]}"""

    @Test
    fun aMissingKeyQuoteIsMended() {
        val turn = AgentRules.parse(garbled, id)
        assertFalse(turn.broken)
        assertEquals(1, turn.actions.size)
        assertEquals("habit_set_many", turn.actions[0].tool)
        val days = turn.actions[0].args.getJSONArray("days")
        assertEquals(2, days.length())
        assertEquals(2.5, days.getJSONObject(0).getDouble("total"), 0.0)
    }

    @Test
    fun trailingCommasAndCutOffAnswersAreMended() {
        assertNotNull(AgentRules.extractJson("""{"reply":"ok","actions":[],}"""))
        val cut = AgentRules.extractJson("""{"reply":"ok","actions":[{"tool":"water_add","args":{"ml":250""")
        assertNotNull(cut)
        assertEquals("water_add", cut!!.getJSONArray("actions").getJSONObject(0).getString("tool"))
        assertNotNull(AgentRules.extractJson("""{"reply":"I will do it and then"""))
    }

    @Test
    fun aValidAnswerIsLeftAlone() {
        val text = """{"reply":"Time: 5 hours","actions":[]}"""
        assertEquals("Time: 5 hours", AgentRules.parse(text, id).reply)
    }

    @Test
    fun anAnswerThatCannotBeReadIsMarkedBrokenAndNeverShownAsCode() {
        val turn = AgentRules.parse("""{"reply": "x", "actions": [ {{{ """, id)
        assertTrue(turn.broken)
        assertEquals("", turn.reply)
        assertTrue(AgentRules.parse("```json\n{ nope", id).broken)
    }

    @Test
    fun plainWordsAreStillShownAsWords() {
        val turn = AgentRules.parse("Sure, 250 ml of water is a glass.", id)
        assertFalse(turn.broken)
        assertEquals("Sure, 250 ml of water is a glass.", turn.reply)
        assertNull(AgentRules.extractJson("no braces here"))
    }

    @Test
    fun theRetryNoteSaysWhatWentWrong() {
        assertTrue(AgentRules.BROKEN_NOTE.contains("valid JSON"))
    }

    @Test
    fun stepsAreWrittenInWords() {
        assertEquals("your Timeline, 1 Nov to 7 Dec", AgentSteps.lookupLabel(AgentLookup("timeline", "2026-11-01", "2026-12-07")))
        assertEquals("the numbers of steps, sleep_h, 1 Nov to 7 Dec", AgentSteps.lookupLabel(AgentLookup("series", "2026-11-01", "2026-12-07", metrics = listOf("steps", "sleep_h"))))
        assertEquals("everything on one day, 3 Dec", AgentSteps.lookupLabel(AgentLookup("day", "2026-12-03", "2026-12-03")))
        assertEquals("money entries matching \"rahul\"", AgentSteps.lookupLabel(AgentLookup("entries", "", "", "rahul")))
    }

    @Test
    fun theStepsOfAnAnswerAreKept() {
        val m = ChatMessage("m", false, "ok", 0L, trace = listOf("Looked up your Timeline", "Prepared 1 card"))
        assertEquals(m.trace, AgentRules.fromJson(AgentRules.toJson(listOf(m)))[0].trace)
        assertTrue(AgentRules.fromJson(AgentRules.toJson(listOf(ChatMessage("m", false, "ok", 0L))))[0].trace.isEmpty())
    }

    @Test
    fun thePromptSaysSetNotAddAndAllowsALongCapabilityList() {
        val p = AgentRules.prompt("snap", emptyList(), "hi", "2026-12-08", "Tue 10:00", false)
        assertTrue(p.contains("habit_check ADDS"))
        assertTrue(p.contains("what you can do"))
        assertTrue(p.contains("check the result"))
        assertFalse(JSONObject("{}").has("x"))
    }
}
