package com.lifetracker.app.data

import java.time.LocalDateTime
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AgentProactiveTest {
    private fun at(h: Int, m: Int = 0) = LocalDateTime.of(2026, 12, 8, h, m) // a Tuesday
    private val fmt: (Double) -> String = { it.toInt().toString() + " Rs" }

    @Test
    fun aQuietDayHasNothingToSay() {
        val f = CheckFacts(20 * 60, habitsLeft = emptyList(), mealsToday = 3, mealDays7 = 7, waterMl = 2500, waterGoal = 2500, waterDays7 = 7, spentToday = 100.0, usualSpend = 300.0)
        assertTrue(AgentCheckRules.due(f, emptySet(), fmt).isEmpty())
    }

    @Test
    fun habitsLeftAreOnlyMentionedInTheEvening() {
        val left = listOf("Gym", "Read")
        assertTrue(AgentCheckRules.due(CheckFacts(15 * 60, habitsLeft = left), emptySet(), fmt).isEmpty())
        val c = AgentCheckRules.due(CheckFacts(19 * 60, habitsLeft = left), emptySet(), fmt)
        assertEquals(listOf("habits"), c.map { it.key })
        assertEquals("2 habits left today: Gym, Read.", c[0].text)
    }

    @Test
    fun noFoodIsOnlyMentionedForSomeoneWhoLogsFood() {
        assertTrue(AgentCheckRules.due(CheckFacts(16 * 60, mealsToday = 0, mealDays7 = 1), emptySet(), fmt).isEmpty())
        assertEquals(listOf("food"), AgentCheckRules.due(CheckFacts(16 * 60, mealsToday = 0, mealDays7 = 5), emptySet(), fmt).map { it.key })
        assertTrue(AgentCheckRules.due(CheckFacts(12 * 60, mealsToday = 0, mealDays7 = 5), emptySet(), fmt).isEmpty())
    }

    @Test
    fun lowWaterNeedsAnEveningAndAHabitOfLoggingIt() {
        val low = CheckFacts(19 * 60, waterMl = 600, waterGoal = 2500, waterDays7 = 5)
        assertEquals(listOf("water"), AgentCheckRules.due(low, emptySet(), fmt).map { it.key })
        assertTrue(AgentCheckRules.due(low.copy(waterDays7 = 1), emptySet(), fmt).isEmpty())
        assertTrue(AgentCheckRules.due(low.copy(waterMl = 1500), emptySet(), fmt).isEmpty())
    }

    @Test
    fun highSpendingNeedsAUsualDayToCompareWith() {
        val f = CheckFacts(16 * 60, spentToday = 900.0, usualSpend = 300.0)
        val c = AgentCheckRules.due(f, emptySet(), fmt)
        assertEquals(listOf("spend"), c.map { it.key })
        assertTrue(c[0].text, c[0].text.contains("900 Rs") && c[0].text.contains("3 times"))
        assertTrue(AgentCheckRules.due(f.copy(usualSpend = 0.0), emptySet(), fmt).isEmpty())
        assertTrue(AgentCheckRules.due(f.copy(spentToday = 600.0), emptySet(), fmt).isEmpty())
    }

    @Test
    fun aThingIsNotSaidTwiceAndThereAreAtMostThreeADay() {
        val f = CheckFacts(19 * 60, habitsLeft = listOf("Gym"), mealsToday = 0, mealDays7 = 5, waterMl = 0, waterGoal = 2500, waterDays7 = 5, spentToday = 1000.0, usualSpend = 100.0)
        assertEquals(listOf("spend", "habits", "food"), AgentCheckRules.due(f, emptySet(), fmt).map { it.key })
        assertEquals(listOf("food"), AgentCheckRules.due(f, setOf("spend", "habits"), fmt).map { it.key })
        assertEquals(listOf("spend"), AgentCheckRules.due(f, setOf("habits", "food"), fmt).map { it.key })
        assertTrue(AgentCheckRules.due(f, setOf("spend", "habits", "food"), fmt).isEmpty())
    }

    @Test
    fun aTurnedOffAreaIsNeverMentioned() {
        assertTrue(AgentCheckRules.due(CheckFacts(20 * 60), emptySet(), fmt).isEmpty())
    }

    @Test
    fun daysAreRead() {
        assertEquals(emptyList<Int>(), AgentTaskRules.parseDays(""))
        assertEquals(emptyList<Int>(), AgentTaskRules.parseDays("daily"))
        assertEquals(listOf(1, 2, 3, 4, 5), AgentTaskRules.parseDays("weekdays"))
        assertEquals(listOf(6, 7), AgentTaskRules.parseDays("weekends"))
        assertEquals(listOf(1, 3, 5), AgentTaskRules.parseDays("fri, mon, wed"))
        assertEquals(emptyList<Int>(), AgentTaskRules.parseDays("mon,tue,wed,thu,fri,sat,sun"))
        try { AgentTaskRules.parseDays("someday"); fail("expected an error") } catch (e: AgentException) { assertTrue(e.message!!.contains("someday")) }
    }

    @Test
    fun tasksSurviveBeingSaved() {
        val tasks = listOf(AgentTask("a", "Plan my day", 8 * 60, emptyList()), AgentTask("b", "Review my week", 20 * 60, listOf(7), enabled = false))
        assertEquals(tasks, AgentTaskRules.decode(AgentTaskRules.encode(tasks)))
        assertTrue(AgentTaskRules.decode("not json").isEmpty())
    }

    @Test
    fun tasksAreWrittenInWords() {
        assertEquals("every day at 08:00: Plan my day", AgentTaskRules.line(AgentTask("a", "Plan my day", 480, emptyList())))
        assertEquals("on Sun at 20:00 (paused): Review", AgentTaskRules.line(AgentTask("b", "Review", 1200, listOf(7), false)))
        assertEquals("on weekdays at 07:30: x", AgentTaskRules.line(AgentTask("c", "x", 450, listOf(1, 2, 3, 4, 5))))
    }

    @Test
    fun aTaskRunsOnceWhenItsTimeComes() {
        val t = AgentTask("a", "Plan", 8 * 60, emptyList())
        assertTrue(AgentTaskRules.dueTasks(listOf(t), at(7, 59), emptySet()).isEmpty())
        assertEquals(listOf(t), AgentTaskRules.dueTasks(listOf(t), at(8, 0), emptySet()))
        assertEquals(listOf(t), AgentTaskRules.dueTasks(listOf(t), at(9, 30), emptySet()))
        assertTrue(AgentTaskRules.dueTasks(listOf(t), at(8, 5), setOf(AgentTaskRules.key(at(8).toLocalDate(), t))).isEmpty())
    }

    @Test
    fun aMissedTaskIsSkippedAfterTheGracePeriod() {
        val t = AgentTask("a", "Plan", 8 * 60, emptyList())
        assertTrue(AgentTaskRules.dueTasks(listOf(t), at(11, 1), emptySet()).isEmpty())
    }

    @Test
    fun tasksRespectTheirDaysAndSwitch() {
        val sunday = AgentTask("a", "Review", 8 * 60, listOf(7))
        assertTrue(AgentTaskRules.dueTasks(listOf(sunday), at(8), emptySet()).isEmpty())
        assertTrue(AgentTaskRules.dueTasks(listOf(sunday.copy(days = listOf(2), enabled = false)), at(8), emptySet()).isEmpty())
        assertEquals(1, AgentTaskRules.dueTasks(listOf(sunday.copy(days = listOf(2))), at(8), emptySet()).size)
    }

    @Test
    fun aCheckinSlotIsDueOnceAndNotWhenItIsTooOld() {
        assertNull(AgentTaskRules.slotDue(at(10, 59), emptySet()))
        assertEquals(11 * 60, AgentTaskRules.slotDue(at(11, 0), emptySet()))
        assertNull(AgentTaskRules.slotDue(at(11, 5), setOf(11 * 60)))
        assertNull(AgentTaskRules.slotDue(at(13, 30), emptySet()))
        assertEquals(15 * 60, AgentTaskRules.slotDue(at(15, 40), setOf(11 * 60)))
    }

    @Test
    fun theNextWakeIsTheEarlierOfCheckinsAndTasks() {
        val task = AgentTask("a", "Plan", 12 * 60, emptyList())
        assertEquals(at(11), AgentTaskRules.nextWake(true, listOf(task), at(9)))
        assertEquals(at(12), AgentTaskRules.nextWake(false, listOf(task), at(9)))
        assertEquals(at(12).plusDays(1), AgentTaskRules.nextWake(false, listOf(task), at(12)))
        assertNull(AgentTaskRules.nextWake(false, emptyList(), at(9)))
        assertNull(AgentTaskRules.nextWake(false, listOf(task.copy(enabled = false)), at(9)))
        assertEquals(at(11).plusDays(1), AgentTaskRules.nextWake(true, emptyList(), at(19, 30)))
    }

    @Test
    fun aTaskOnOtherDaysWakesOnTheNextOne() {
        val sunday = AgentTask("a", "Review", 20 * 60, listOf(7))
        assertEquals(LocalDateTime.of(2026, 12, 13, 20, 0), AgentTaskRules.nextWake(false, listOf(sunday), at(9)))
    }

    @Test
    fun theNotificationIsShortAndSaysWhenChangesWait() {
        assertEquals("Line one Line two", AgentTaskRules.shortText("Line one\nLine two", 0))
        assertTrue(AgentTaskRules.shortText("Plan", 2).endsWith("(2 changes waiting for your OK)"))
        assertEquals(220, AgentTaskRules.shortText("x".repeat(500), 0).length)
    }

    @Test
    fun theTaskToolsAreKnownLabelledAndTaughtToTheModel() {
        listOf("task_add", "task_delete").forEach { tool ->
            assertTrue("$tool is not a tool", tool in AgentRules.TOOL_NAMES)
            assertTrue("$tool has no label", AgentRules.describe(tool, JSONObject()) != tool)
            assertTrue(tool in AgentDo.TOOLS)
        }
        assertFalse(AgentRules.isDestructive("task_add"))
        assertTrue(AgentRules.isDestructive("task_delete"))
        val p = AgentRules.prompt("snap", emptyList(), "hi", "2026-12-08", "Tue 10:00", false)
        assertTrue(p.contains("- task_add "))
        assertTrue(p.contains("checkins"))
    }

    @Test
    fun theTaskFramingTellsTheModelHowToStaySilent() {
        val f = AgentTaskRules.framing("tell me if I overspend")
        assertTrue(f.contains("tell me if I overspend"))
        assertTrue(f.contains("SKIP"))
    }

    @Test
    fun theNudgeTurnsAreParsed() {
        val turn = AgentRules.parse(
            """{"reply":"ok","actions":[{"tool":"task_add","args":{"prompt":"Plan my day","time":"08:00","days":"weekdays"},"summary":"x"},{"tool":"nudges_set","args":{"checkins":true},"summary":"y"}]}""",
            { "id" },
        )
        assertEquals(listOf("task_add", "nudges_set"), turn.actions.map { it.tool })
    }
}
