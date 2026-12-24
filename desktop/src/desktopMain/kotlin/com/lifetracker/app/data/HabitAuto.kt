package com.lifetracker.app.data

import java.time.LocalDate
import org.json.JSONObject

/**
 * "Tick this habit by itself": a habit can carry a rule such as "steps 8000 or more" or "sleep 7 hours or more". The rule lives in the
 * habit's own record (key `bandRule`), so it travels with the habit. No Android in this part, so it can be tested.
 */
object HabitAuto {
    enum class Metric(val key: String, val label: String, val unit: String, val start: Double) {
        STEPS("steps", "Steps", "steps", 8000.0),
        SLEEP("sleep", "Sleep", "hours", 7.0),
        WORKOUT_MIN("workout_min", "Workout time", "minutes", 30.0),
        WORKOUTS("workouts", "Workouts", "workouts", 1.0),
    }

    data class Rule(val metric: Metric, val min: Double)

    /** What one day held, as far as the band and phone know. */
    data class Facts(val steps: Int = 0, val sleepMin: Int = 0, val workoutMin: Int = 0, val workouts: Int = 0)

    private const val KEY = "bandRule"

    fun read(raw: String): Rule? {
        val o = runCatching { JSONObject(raw).optJSONObject(KEY) }.getOrNull() ?: return null
        val metric = Metric.values().firstOrNull { it.key == o.optString("metric") } ?: return null
        val min = o.optDouble("min", 0.0)
        return if (min <= 0.0) null else Rule(metric, min)
    }

    /** The record with the rule set, or removed when [rule] is null. A record that cannot be read is returned as it was. */
    fun write(raw: String, rule: Rule?): String = runCatching {
        val o = JSONObject(raw)
        if (rule == null) o.remove(KEY) else o.put(KEY, JSONObject().put("metric", rule.metric.key).put("min", rule.min))
        o.toString()
    }.getOrDefault(raw)

    fun value(rule: Rule, facts: Facts): Double = when (rule.metric) {
        Metric.STEPS -> facts.steps.toDouble()
        Metric.SLEEP -> facts.sleepMin / 60.0
        Metric.WORKOUT_MIN -> facts.workoutMin.toDouble()
        Metric.WORKOUTS -> facts.workouts.toDouble()
    }

    fun met(rule: Rule, facts: Facts): Boolean = value(rule, facts) >= rule.min - 1e-9

    fun describe(rule: Rule): String {
        val n = if (rule.min % 1.0 == 0.0) rule.min.toLong().toString() else rule.min.toString()
        return "${rule.metric.label} $n ${rule.metric.unit} or more"
    }

    /** Whether a day may be ticked for this habit: a habit with a rule, a day it was running, nothing recorded, and not ticked by it before. */
    fun mayTick(habit: HabitEntity, date: LocalDate, existing: CompletionEntity?, alreadyDone: Boolean): Boolean {
        if (habit.archived || habit.deletedAt > 0L || habit.kind == HabitStats.KIND_RELAPSE) return false
        if (HabitSteps.isChecklist(habit)) return false
        if (existing != null || alreadyDone) return false
        val started = runCatching { LocalDate.parse(habit.startedOn) }.getOrNull()
        return started == null || !date.isBefore(started)
    }

    /** The amount to record for a tick: the habit's goal for the day. */
    fun amount(habit: HabitEntity): Double = habit.target.coerceAtLeast(1.0)
}
