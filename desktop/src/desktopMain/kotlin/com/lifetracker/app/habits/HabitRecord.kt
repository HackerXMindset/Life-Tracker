package com.lifetracker.app.habits

import com.lifetracker.app.data.CompletionEntity
import com.lifetracker.app.data.HabitClears
import com.lifetracker.app.data.HabitEntity
import com.lifetracker.app.data.HabitRules
import com.lifetracker.app.data.HabitStep
import com.lifetracker.app.data.HabitSteps
import com.lifetracker.app.data.HabitTicks
import java.time.LocalDate

/** A habit's stored days turned into its rules, the way the phone's Habits tab does it. */
class HabitRecord(
    val rules: HabitRules,
    val counts: Map<LocalDate, Double>,
    val steps: List<HabitStep>,
    val ticked: Map<LocalDate, Set<String>>,
) {
    companion object {
        fun of(habit: HabitEntity, completions: List<CompletionEntity>, today: LocalDate): HabitRecord {
            val counts = HashMap<LocalDate, Double>()
            val times = HashMap<LocalDate, List<Int>>()
            val ticked = HashMap<LocalDate, Set<String>>()
            val steps = if (HabitSteps.isChecklist(habit)) HabitSteps.read(habit.raw) else emptyList()
            for (c in HabitClears.visible(completions, habit.clearedAt)) {
                val day = runCatching { LocalDate.parse(c.date) }.getOrNull() ?: continue
                counts[day] = if (steps.isEmpty()) c.count else HabitSteps.dayCount(c, steps)
                if (steps.isNotEmpty()) HabitSteps.ticked(c, steps).takeIf { it.isNotEmpty() }?.let { ticked[day] = it }
                HabitTicks.times(c).takeIf { it.isNotEmpty() }?.let { times[day] = it }
            }
            return HabitRecord(HabitRules.of(habit, counts, today, times, ticked), counts, steps, ticked)
        }
    }
}
