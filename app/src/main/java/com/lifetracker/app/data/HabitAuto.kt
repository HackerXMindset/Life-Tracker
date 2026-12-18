package com.lifetracker.app.data

import android.content.Context
import androidx.core.content.edit
import java.time.LocalDate
import java.time.ZoneId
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

/** Ticks habits that have a rule, from steps, sleep and workouts. Never touches a day that already has a record or one it ticked before (so unticking sticks). */
object HabitAutoTick {
    private const val PREFS = "habit_auto"
    private const val DAYS = 3L

    suspend fun run(context: Context, today: LocalDate = LocalDate.now()) {
        val db = AppDatabase.get(context)
        val habits = db.habitDao().allHabits().mapNotNull { h -> HabitAuto.read(h.raw)?.let { h to it } }
        if (habits.isEmpty()) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val done = (prefs.getStringSet("done", emptySet()) ?: emptySet()).toMutableSet()
        val limit = today.minusDays(14).toString()
        done.removeAll { it.substringAfter('|') < limit }
        val zone = ZoneId.systemDefault()
        val stamped = ArrayList<String>()
        for (back in 0 until DAYS) {
            val date = today.minusDays(back)
            val key = date.toString()
            val steps = db.stepDao().day(key)?.steps ?: 0
            val night = db.sleepDao().night(key)
            val from = date.atStartOfDay(zone).toInstant().toEpochMilli()
            val to = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val sessions = runCatching { db.hcDao().overlapping("ExerciseSessionRecord", from, to) }.getOrDefault(emptyList())
            val minutes = sessions.sumOf { (minOf(it.endMs, to) - maxOf(it.startMs, from)).coerceAtLeast(0L) } / 60_000L
            val facts = HabitAuto.Facts(steps, night?.let { SleepStats.minutes(it) } ?: 0, minutes.toInt(), sessions.size)
            for ((habit, rule) in habits) {
                val mark = habit.id + "|" + key
                val existing = db.habitDao().completion(habit.id, key)
                if (!HabitAuto.mayTick(habit, date, existing, mark in done)) continue
                if (!HabitAuto.met(rule, facts)) continue
                db.habitDao().upsertCompletion(HabitTicks.add(null, habit.id, key, HabitAuto.amount(habit), null))
                done += mark
                stamped += habit.id
            }
        }
        prefs.edit { putStringSet("done", done) }
        if (stamped.isNotEmpty()) HabitSyncState(context).stamp(*stamped.distinct().toTypedArray())
    }
}
