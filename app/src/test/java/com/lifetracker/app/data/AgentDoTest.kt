package com.lifetracker.app.data

import java.time.LocalDate
import java.time.ZoneId
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AgentDoTest {
    private val utc = ZoneId.of("UTC")
    private val now = LocalDate.parse("2026-12-08").atTime(10, 0).atZone(utc).toInstant().toEpochMilli()

    @Test
    fun screenNamesAreMatchedLoosely() {
        assertEquals("Money", AgentNav.resolve("the Money tab")!!.tab)
        assertEquals("Money", AgentNav.resolve("budget")!!.tab)
        assertEquals("Rules", AgentNav.resolve("Rules page")!!.page)
        assertEquals("Steps", AgentNav.resolve("Sleep")!!.page)
        assertEquals("MoneyStats", AgentNav.resolve("money stats")!!.page)
        assertEquals("Location", AgentNav.resolve("places")!!.page)
        assertNull(AgentNav.resolve("the moon"))
        assertNull(AgentNav.resolve("   "))
    }

    @Test
    fun everyScreenNameResolves() {
        AgentNav.NAMES.forEach { assertNotNull("$it does not resolve", AgentNav.resolve(it)) }
    }

    @Test
    fun aRequestIsHeldUntilConsumed() {
        AgentNav.open(AgentNav.resolve("stats")!!)
        assertEquals("Stats", AgentNav.requests.value!!.tab)
        AgentNav.consume()
        assertNull(AgentNav.requests.value)
    }

    @Test
    fun aReminderInMinutesOrAtATime() {
        assertEquals(now + 20 * 60_000L, AgentReminderRules.whenMs(null, null, 20, now, utc))
        val evening = AgentReminderRules.whenMs(null, 18 * 60 + 30, null, now, utc)
        assertEquals(LocalDate.parse("2026-12-08").atTime(18, 30).atZone(utc).toInstant().toEpochMilli(), evening)
        val tomorrow = AgentReminderRules.whenMs(LocalDate.parse("2026-12-09"), 8 * 60, null, now, utc)
        assertTrue(tomorrow > evening)
    }

    @Test
    fun aReminderInThePastOrWithoutATimeIsRefused() {
        listOf<() -> Long>(
            { AgentReminderRules.whenMs(null, 9 * 60, null, now, utc) },
            { AgentReminderRules.whenMs(null, null, null, now, utc) },
            { AgentReminderRules.whenMs(null, null, 0, now, utc) },
        ).forEach { f ->
            try {
                f()
                fail("expected an error")
            } catch (e: AgentException) {
                assertTrue(e.message!!.isNotEmpty())
            }
        }
    }

    @Test
    fun remindersSurviveBeingSaved() {
        val items = listOf(AgentReminderRules.Item("a", now + 1000, "call mom"), AgentReminderRules.Item("b", now - 5, "pay rent"))
        val back = AgentReminderRules.decode(AgentReminderRules.encode(items))
        assertEquals(listOf("call mom", "pay rent"), back.map { it.text })
        assertEquals(listOf("b"), AgentReminderRules.due(back, now).map { it.id })
        assertEquals("b", AgentReminderRules.next(back)!!.id)
        assertTrue(AgentReminderRules.decode("not json").isEmpty())
        assertTrue(AgentReminderRules.lines(items, utc).any { it.endsWith("call mom") })
    }

    @Test
    fun dayWords() {
        assertEquals(1, AgentDo.dayNumber("Monday"))
        assertEquals(7, AgentDo.dayNumber("sun"))
        assertEquals(3, AgentDo.dayNumber("3"))
        assertNull(AgentDo.dayNumber("8"))
        assertNull(AgentDo.dayNumber("someday"))
    }

    @Test
    fun everyNewToolIsKnownAndLabelled() {
        AgentDo.TOOLS.forEach { tool ->
            assertTrue("$tool is not a tool", tool in AgentRules.TOOL_NAMES)
            assertTrue("$tool has no label", AgentRules.describe(tool, JSONObject()) != tool)
        }
    }

    @Test
    fun deletesAreRed() {
        listOf("reminder_delete", "rule_delete", "place_delete", "goal_delete").forEach { assertTrue(it, AgentRules.isDestructive(it)) }
        listOf("rule_add", "rule_enable", "screen_open", "feature_set").forEach { assertTrue(it, !AgentRules.isDestructive(it)) }
    }

    @Test
    fun thePromptTeachesTheNewTools() {
        val p = AgentRules.prompt("snap", emptyList(), "hi", "2026-12-08", "Tue 10:00", false)
        listOf("screen_open", "reminder_set", "rule_add", "place_add", "goal_add", "feature_set", "nudges_set").forEach {
            assertTrue("$it missing", p.contains("- $it "))
        }
        assertTrue(p.contains("Money stats") || p.contains("money stats"))
    }

    @Test
    fun theModelsRuleActionIsParsed() {
        val turn = AgentRules.parse(
            """{"reply":"ok","actions":[{"tool":"rule_add","args":{"name":"Gym nudge","when":{"kind":"arrive","place":"Gym"},"do":[{"kind":"notify","title":"Workout!"}]},"summary":"x"}]}""",
            { "id" },
        )
        assertEquals(listOf("rule_add"), turn.actions.map { it.tool })
        assertEquals("arrive", turn.actions[0].args.getJSONObject("when").getString("kind"))
    }
}
