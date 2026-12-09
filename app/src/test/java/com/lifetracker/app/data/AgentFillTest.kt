package com.lifetracker.app.data

import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AgentFillTest {
    private val today = LocalDate.parse("2026-12-09")

    private fun entry(date: String, from: Int, to: Int?) = EntryEntity(0, date, from, to, "sleep", "Sleep", "")

    @Test
    fun hoursAndMinutesAreRecognisedAndOtherUnitsAreNot() {
        assertEquals(1.0 / 60.0, AgentFill.factor("Hour")!!, 1e-12)
        assertEquals(1.0 / 60.0, AgentFill.factor("hours")!!, 1e-12)
        assertEquals(1.0 / 60.0, AgentFill.factor("h")!!, 1e-12)
        assertEquals(1.0, AgentFill.factor("min")!!, 0.0)
        assertEquals(1.0, AgentFill.factor("Minutes")!!, 0.0)
        assertNull(AgentFill.factor("pages"))
        assertNull(AgentFill.factor(""))
    }

    @Test
    fun theTimeOfADayIsAddedUp() {
        val entries = listOf(entry("2026-12-06", 8 * 60, 10 * 60 + 30), entry("2026-12-06", 14 * 60, 15 * 60), entry("2026-12-05", 0, 6 * 60 + 45))
        val days = AgentFill.plan(entries, emptyMap(), 1.0 / 60.0, true)
        assertEquals(listOf("2026-12-05" to 6.75, "2026-12-06" to 3.5), days)
    }

    @Test
    fun onlyDaysWhereTheHabitIsEmptyAreFilled() {
        val entries = listOf(entry("2026-12-05", 0, 360), entry("2026-12-06", 0, 420), entry("2026-12-07", 0, 480))
        val have = mapOf("2026-12-05" to 6.0, "2026-12-06" to 0.0)
        assertEquals(listOf("2026-12-06" to 7.0, "2026-12-07" to 8.0), AgentFill.plan(entries, have, 1.0 / 60.0, true))
        assertEquals(3, AgentFill.plan(entries, have, 1.0 / 60.0, false).size)
    }

    @Test
    fun minutesAreWholeNumbers() {
        val days = AgentFill.plan(listOf(entry("2026-12-05", 0, 95)), emptyMap(), 1.0, true)
        assertEquals(listOf("2026-12-05" to 95.0), days)
    }

    @Test
    fun entriesWithoutAnEndOrWithNoLengthAreIgnored() {
        val entries = listOf(entry("2026-12-05", 600, null), entry("2026-12-05", 700, 700), entry("2026-12-05", 800, 700))
        assertTrue(AgentFill.plan(entries, emptyMap(), 1.0, true).isEmpty())
    }

    @Test
    fun theDatesAreChecked() {
        AgentFill.checkRange(today.minusDays(29), today, today)
        listOf(
            { AgentFill.checkRange(today, today.plusDays(1), today) },
            { AgentFill.checkRange(today, today.minusDays(3), today) },
            { AgentFill.checkRange(today.minusDays(100), today, today) },
        ).forEach { check ->
            try {
                check()
                fail("expected an error")
            } catch (e: AgentException) {
                assertTrue(e.message!!.isNotEmpty())
            }
        }
    }

    @Test
    fun theCardNamesWhatIsFilled() {
        val days = listOf("2026-12-05" to 6.75, "2026-12-06" to 3.5)
        assertEquals("Fill Sleep from Timeline Sleep for 2 days: 5 Dec 6.8, 6 Dec 3.5".replace("6.8", AgentAnalysis.fmt(6.75)), AgentFill.line("Sleep", "Sleep", days))
        assertTrue(AgentFill.line("Sleep", "Sleep", (1..9).map { "2026-11-%02d".format(it) to 6.0 }).endsWith("and 3 more"))
    }

    @Test
    fun theNewToolsAreKnownLabelledAndTaught() {
        listOf("habit_fill_from_timeline", "theme_set").forEach { tool ->
            assertTrue("$tool is not a tool", tool in AgentRules.TOOL_NAMES)
            assertTrue("$tool has no label", AgentRules.describe(tool, JSONObject()) != tool)
            assertFalse(AgentRules.isDestructive(tool))
        }
        assertEquals(AgentArea.HABITS, AgentVisibility.areaOf("habit_fill_from_timeline"))
        assertTrue("theme_set" in AgentDo.TOOLS)
        val p = AgentRules.prompt("snap", emptyList(), "hi", "2026-12-09", "Wed 10:00", false)
        assertTrue(p.contains("- habit_fill_from_timeline "))
        assertTrue(p.contains("- theme_set "))
    }

    @Test
    fun theThemeIsReadFromWordsOrNames() {
        assertEquals(com.lifetracker.app.ui.theme.ThemeMode.Dark, AgentDo.themeOf("dark"))
        assertEquals(com.lifetracker.app.ui.theme.ThemeMode.Light, AgentDo.themeOf(" Light "))
        assertEquals(com.lifetracker.app.ui.theme.ThemeMode.System, AgentDo.themeOf("SYSTEM"))
        try {
            AgentDo.themeOf("purple")
            fail("expected an error")
        } catch (e: AgentException) {
            assertTrue(e.message!!.contains("light, dark or system"))
        }
    }

    @Test
    fun theWelcomeOffersAMorningPlanAndAnEveningReview() {
        var n = 0
        val actions = AgentProactive.welcomeActions { "id${n++}" }
        assertEquals(listOf("task_add", "task_add"), actions.map { it.tool })
        assertEquals(listOf("08:00", "21:30"), actions.map { it.args.getString("time") })
        assertTrue(actions.all { it.pending && it.args.getString("days") == "daily" })
        assertTrue(AgentProactive.welcomeText().contains("Nudges"))
        // Each suggested task is a task the rules accept.
        actions.forEach { a ->
            assertTrue(a.args.getString("prompt").length <= AgentTaskRules.MAX_PROMPT)
            assertTrue(AgentFood.minuteOf(a.args.getString("time")) != null)
        }
    }
}
