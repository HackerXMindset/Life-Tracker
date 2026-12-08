package com.lifetracker.app.data

import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AgentStepsTest {
    private val today = LocalDate.parse("2026-12-08")

    private fun many(json: String) = JSONObject("""{"habit":"Sleep","days":$json}""")

    private fun msg(next: String, vararg actions: AgentAction) = ChatMessage("m", false, "ok", 0L, actions = actions.toList(), next = next)

    private fun act(status: String, result: String = "") = AgentAction("a", "habit_set_many", JSONObject(), "Set Sleep for 2 days", status, result)

    @Test
    fun theDaysAreSortedAndCheckedAgainstToday() {
        val days = AgentSteps.habitDays(many("""[{"date":"2026-12-03","total":7},{"date":"2026-12-01","total":6.5}]"""), today)
        assertEquals(listOf("2026-12-01" to 6.5, "2026-12-03" to 7.0), days)
    }

    @Test
    fun aDayThatHasNotComeIsRefused() {
        try {
            AgentSteps.habitDays(many("""[{"date":"2026-12-09","total":7}]"""), today)
            fail("expected an error")
        } catch (e: AgentException) {
            assertTrue(e.message!!.contains("has not come yet"))
        }
    }

    @Test
    fun badDaysAreRefused() {
        listOf("""[]""", """[{"date":"nope","total":1}]""", """[{"date":"2026-12-01"}]""", """[{"date":"2026-12-01","total":-3}]""", """["x"]""").forEach { json ->
            try {
                AgentSteps.habitDays(many(json), today)
                fail("expected an error for $json")
            } catch (e: AgentException) {
                assertTrue(e.message!!.isNotEmpty())
            }
        }
        try {
            AgentSteps.habitDays(JSONObject("""{"habit":"Sleep"}"""), today)
            fail("expected an error")
        } catch (e: AgentException) {
            assertTrue(e.message!!.contains("days"))
        }
    }

    @Test
    fun tooManyDaysAreRefused() {
        val json = (0..AgentSteps.MAX_DAYS).joinToString(",", "[", "]") { """{"date":"${today.minusDays(it.toLong())}","total":1}""" }
        try {
            AgentSteps.habitDays(many(json), today)
            fail("expected an error")
        } catch (e: AgentException) {
            assertTrue(e.message!!.contains("parts"))
        }
    }

    @Test
    fun theSameDayTwiceKeepsTheLastTotal() {
        val days = AgentSteps.habitDays(many("""[{"date":"2026-12-01","total":5},{"date":"2026-12-01","total":8}]"""), today)
        assertEquals(listOf("2026-12-01" to 8.0), days)
    }

    @Test
    fun theCardNamesTheHabitAndTheFirstDays() {
        val days = (1..9).map { "2026-11-%02d".format(it) to 6.0 }
        val line = AgentSteps.habitDaysLine("Sleep", days)
        assertEquals("Set Sleep for 9 days: 1 Nov 6, 2 Nov 6, 3 Nov 6, 4 Nov 6, 5 Nov 6, 6 Nov 6, and 3 more", line)
        assertEquals("Set Sleep for 1 day: 5 Dec 7.5", AgentSteps.habitDaysLine("Sleep", listOf("2026-12-05" to 7.5)))
    }

    @Test
    fun theNewToolIsKnownLabelledAndInTheHabitsArea() {
        assertTrue("habit_set_many" in AgentRules.TOOL_NAMES)
        assertTrue(AgentRules.describe("habit_set_many", JSONObject()) != "habit_set_many")
        assertEquals(AgentArea.HABITS, AgentVisibility.areaOf("habit_set_many"))
        assertFalse(AgentRules.isDestructive("habit_set_many"))
    }

    @Test
    fun theModelsNextStepIsParsedAndKept() {
        val turn = AgentRules.parse("""{"reply":"ok","actions":[{"tool":"water_add","args":{"ml":250}}],"next":"Then I will check the days"}""", { "id" })
        assertEquals("Then I will check the days", turn.next)
        assertEquals("", AgentRules.parse("""{"reply":"ok","actions":[]}""", { "id" }).next)
        assertEquals("", AgentRules.parse("""{"reply":"ok","actions":[],"next":null}""", { "id" }).next)
    }

    @Test
    fun theNextStepSurvivesBeingSaved() {
        val saved = AgentRules.fromJson(AgentRules.toJson(listOf(msg("do more", act(AgentAction.PENDING)))))
        assertEquals("do more", saved[0].next)
        assertEquals("", AgentRules.fromJson(AgentRules.toJson(listOf(msg("")))).first().next)
    }

    @Test
    fun theAssistantIsToldWhatTheActionsDid() {
        val text = AgentSteps.continuation(msg("Fill the rest", act(AgentAction.DONE, "Set Sleep for 2 days"), act(AgentAction.FAILED, "There is no habit")))
        assertTrue(text, text.contains("-> done: Set Sleep for 2 days"))
        assertTrue(text, text.contains("-> FAILED: There is no habit"))
        assertTrue(text, text.contains("Fill the rest"))
        assertTrue(text, text.contains("not a new message from the user"))
    }

    @Test
    fun theJobGoesOnOnlyWhenEverythingIsSettledAndNothingWasSkipped() {
        assertTrue(AgentSteps.shouldContinue(msg("more", act(AgentAction.DONE)), 0))
        assertTrue(AgentSteps.shouldContinue(msg("more", act(AgentAction.FAILED, "x")), 3))
        assertFalse(AgentSteps.shouldContinue(msg("", act(AgentAction.DONE)), 0))
        assertFalse(AgentSteps.shouldContinue(msg("more", act(AgentAction.PENDING)), 0))
        assertFalse(AgentSteps.shouldContinue(msg("more", act(AgentAction.SKIPPED)), 0))
        assertFalse(AgentSteps.shouldContinue(msg("more", act(AgentAction.REPLACED)), 0))
        assertFalse(AgentSteps.shouldContinue(msg("more", act(AgentAction.DONE)), AgentSteps.MAX_STEPS))
    }

    @Test
    fun thePromptTeachesStepsAndBatches() {
        val p = AgentRules.prompt("snap", emptyList(), "hi", "2026-12-08", "Tue 10:00", false)
        assertTrue(p.contains("\"next\""))
        assertTrue(p.contains("- habit_set_many "))
        assertTrue(p.contains("Never say you cannot do or read something before checking"))
    }

    @Test
    fun moreLookupsAndActionsAreAllowed() {
        assertEquals(8, AgentRules.MAX_LOOKUPS)
        assertEquals(25, AgentRules.MAX_ACTIONS)
    }
}
