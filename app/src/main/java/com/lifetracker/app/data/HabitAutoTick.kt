package com.lifetracker.app.data

import android.content.Context
import androidx.core.content.edit
import java.time.LocalDate
import java.time.ZoneId

/**
 * Ticks habits that have a rule, from steps, sleep and workouts, for every day since the habit started. Never touches a day that already
 * has a record or one it ticked before (so unticking sticks).
 */
object HabitAutoTick {
    private const val PREFS = "habit_auto"

    suspend fun run(context: Context, today: LocalDate = LocalDate.now()) {
        val db = AppDatabase.get(context)
        val habits = db.habitDao().allHabits().mapNotNull { h -> HabitAuto.read(h.raw)?.let { h to it } }
        if (habits.isEmpty()) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val done = (prefs.getStringSet("done", emptySet()) ?: emptySet()).toMutableSet()
        val zone = ZoneId.systemDefault()
        val steps = db.stepDao().allDays().associate { it.date to it.steps }
        val nights = db.sleepDao().allNights().associateBy { it.date }
        val completions = db.habitDao().allCompletions().mapTo(HashSet()) { it.habitId + "|" + it.date }
        val sessions = runCatching { db.hcDao().workouts(100_000) }.getOrDefault(emptyList())
        val stamped = ArrayList<String>()
        for ((habit, rule) in habits) {
            val start = runCatching { LocalDate.parse(habit.startedOn) }.getOrNull() ?: today.minusDays(365)
            var date = start
            while (!date.isAfter(today)) {
                val key = date.toString()
                val mark = habit.id + "|" + key
                if (mark !in completions && mark !in done) {
                    val from = date.atStartOfDay(zone).toInstant().toEpochMilli()
                    val to = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                    val day = sessions.filter { it.endMs > from && it.startMs < to }
                    val minutes = day.sumOf { (minOf(it.endMs, to) - maxOf(it.startMs, from)).coerceAtLeast(0L) } / 60_000L
                    val facts = HabitAuto.Facts(steps[key] ?: 0, nights[key]?.let { SleepStats.minutes(it) } ?: 0, minutes.toInt(), day.size)
                    if (HabitAuto.mayTick(habit, date, null, false) && HabitAuto.met(rule, facts)) {
                        db.habitDao().upsertCompletion(HabitTicks.add(null, habit.id, key, HabitAuto.amount(habit), null))
                        done += mark
                        stamped += habit.id
                    }
                }
                date = date.plusDays(1)
            }
        }
        prefs.edit { putStringSet("done", done) }
        if (stamped.isNotEmpty()) HabitSyncState(context).stamp(*stamped.distinct().toTypedArray())
    }
}
