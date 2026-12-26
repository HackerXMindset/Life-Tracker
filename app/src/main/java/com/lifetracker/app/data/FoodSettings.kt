package com.lifetracker.app.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Choices for the Food tab, kept on the phone and saved in the backup with every other setting. */
object FoodSettings {
    private const val FILE = "food_tracking"
    private val tick = MutableStateFlow(0)

    /** Goes up each time something changes, so an open screen can look again. */
    val changes: StateFlow<Int> = tick

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun changed() {
        tick.value = tick.value + 1
    }

    fun isOn(context: Context, part: FoodPart): Boolean = prefs(context).getBoolean("on_" + part.id, part.onByDefault)

    fun setOn(context: Context, part: FoodPart, on: Boolean) {
        prefs(context).edit { putBoolean("on_" + part.id, on) }
        changed()
    }

    /** Whether one detail is shown beneath each individual food row. */
    fun isEntryFieldOn(context: Context, field: FoodEntryField): Boolean =
        prefs(context).getBoolean("entry_" + field.id, field.onByDefault)

    /** Hides or shows one individual-food value without changing the logged food or its totals. */
    fun setEntryFieldOn(context: Context, field: FoodEntryField, on: Boolean) {
        prefs(context).edit { putBoolean("entry_" + field.id, on) }
        changed()
    }

    /** The order you put the parts in, as part ids (parts you never moved are not in it). */
    fun order(context: Context): List<String> = (prefs(context).getString("order", "") ?: "").split(',').filter { it.isNotBlank() }

    /** Moves [part] one place up (-1) or down (1) inside its stack [parts]. */
    fun move(context: Context, parts: List<FoodPart>, part: FoodPart, delta: Int) {
        val next = FoodPartOrder.move(order(context), parts, part, delta)
        prefs(context).edit { putString("order", next.joinToString(",")) }
        changed()
    }

    /** Calories burned on a day, typed in by hand; they are added to that day's budget. */
    fun burnedKcal(context: Context, date: String): Int = prefs(context).getInt("burned_$date", 0)

    fun setBurnedKcal(context: Context, date: String, kcal: Int) {
        prefs(context).edit { if (kcal <= 0) remove("burned_$date") else putInt("burned_$date", kcal.coerceAtMost(20_000)) }
        changed()
    }

    /** The nutrients the vitamin watch keeps an eye on (ids from the nutrient list). */
    fun watchIds(context: Context): Set<String> = prefs(context).getStringSet("watch_ids", emptySet()) ?: emptySet()

    fun setWatch(context: Context, id: String, on: Boolean) {
        val all = watchIds(context).toMutableSet()
        if (on) all += id else all -= id
        prefs(context).edit { putStringSet("watch_ids", all) }
        changed()
    }

    /** Lets the screens look again after something changed outside them (a reminder button, say). */
    fun touch() = changed()

    /** Meal reminders: off until you switch them on; each meal has its own time and can be left out. */
    fun mealReminders(context: Context): Boolean = prefs(context).getBoolean("meal_reminders", false)

    fun setMealReminders(context: Context, on: Boolean) {
        prefs(context).edit { putBoolean("meal_reminders", on) }
        changed()
    }

    fun mealRemindOn(context: Context, meal: String): Boolean = prefs(context).getBoolean("remind_on_$meal", true)

    fun setMealRemindOn(context: Context, meal: String, on: Boolean) {
        prefs(context).edit { putBoolean("remind_on_$meal", on) }
        changed()
    }

    fun mealMinute(context: Context, meal: String): Int = prefs(context).getInt("remind_at_$meal", FoodReminderRules.defaultMinute(meal))

    fun setMealMinute(context: Context, meal: String, minute: Int) {
        prefs(context).edit { putInt("remind_at_$meal", minute.coerceIn(0, 1439)) }
        changed()
    }

    /** Water reminders: off until you switch them on; they ring every [WaterWindow.interval] minutes between [WaterWindow.start] and [WaterWindow.end]. */
    class WaterWindow(val start: Int, val end: Int, val interval: Int)

    fun waterReminders(context: Context): Boolean = prefs(context).getBoolean("water_reminders", false)

    fun setWaterReminders(context: Context, on: Boolean) {
        prefs(context).edit { putBoolean("water_reminders", on) }
        changed()
    }

    fun waterWindow(context: Context): WaterWindow {
        val p = prefs(context)
        val start = p.getInt("water_from", 8 * 60).coerceIn(0, 1379)
        val end = p.getInt("water_to", 22 * 60).coerceIn(start + 60, 1439)
        return WaterWindow(start, end, p.getInt("water_every", 120).coerceIn(30, 360))
    }

    fun setWaterWindow(context: Context, start: Int, end: Int, interval: Int) {
        prefs(context).edit { putInt("water_from", start.coerceIn(0, 1379)); putInt("water_to", end.coerceIn(60, 1439)); putInt("water_every", interval.coerceIn(30, 360)) }
        changed()
    }

    /** The paper-style animation while a photo or text is being read and when the answer comes back (on to start; you can switch it off). */
    fun readingAnimation(context: Context): Boolean = prefs(context).getBoolean("reading_animation", true)

    fun setReadingAnimation(context: Context, on: Boolean) {
        prefs(context).edit { putBoolean("reading_animation", on) }
        changed()
    }

    /** What you told the app about your body, for BMI and a calorie target. Kept on this phone and in your backup. */
    fun bodyProfile(context: Context): BodyProfile {
        val sp = prefs(context)
        return BodyProfile(
            sex = Sex.fromKey(sp.getString("body_sex", null)),
            birthYear = sp.getInt("body_birth_year", 0),
            heightCm = sp.getFloat("body_height_cm", 0f).toDouble(),
            activity = Activity.entries.getOrElse(sp.getInt("body_activity", Activity.LOW.ordinal)) { Activity.LOW },
            goal = GoalKind.fromKey(sp.getString("body_goal", null)),
            paceKg = sp.getFloat("body_pace", 0.5f).toDouble(),
            since = sp.getString("body_since", "").orEmpty(),
        )
    }

    fun setBodyProfile(context: Context, profile: BodyProfile) {
        prefs(context).edit {
            putString("body_sex", profile.sex?.key ?: "")
            putInt("body_birth_year", profile.birthYear)
            putFloat("body_height_cm", profile.heightCm.toFloat())
            putInt("body_activity", profile.activity.ordinal)
            putString("body_goal", profile.goal.key)
            putFloat("body_pace", profile.paceKg.toFloat())
            putString("body_since", profile.since)
        }
        changed()
    }

    /** Whether the daily goal follows your Body setup (weight, activity, goal) by itself. On; setting a goal by hand turns it off. */
    fun autoGoal(context: Context): Boolean = prefs(context).getBoolean("auto_goal", true)

    fun setAutoGoal(context: Context, on: Boolean) {
        prefs(context).edit { putBoolean("auto_goal", on) }
        changed()
    }

    /** The period the stats window opens on: the last one you used ([StatPeriod.key]). */
    fun statPeriod(context: Context): StatPeriod = StatPeriod.fromKey(prefs(context).getString("stat_period", null))

    fun setStatPeriod(context: Context, period: StatPeriod) {
        prefs(context).edit { putString("stat_period", period.key) }
    }

    /** Which view of the days the Food tab opens on: the last one you used ([FoodView.key]). */
    fun foodView(context: Context): FoodView = FoodView.fromKey(prefs(context).getString("food_view", null))

    fun setFoodView(context: Context, view: FoodView) {
        prefs(context).edit { putString("food_view", view.key) }
    }

    /** The habits of the Habits tab that show in the Food tab (their ticks sit beside the meals). Only the ones you pick. */
    fun watchedHabits(context: Context): List<String> =
        prefs(context).getString("watched_habits", "").orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }

    fun setWatchedHabits(context: Context, ids: List<String>) {
        prefs(context).edit { putString("watched_habits", ids.distinct().joinToString(",")) }
        changed()
    }

    /** The habit that mirrors the water of the Food tab ("" until one is picked or made). */
    fun waterHabit(context: Context): String = prefs(context).getString("water_habit", "").orEmpty()

    fun setWaterHabit(context: Context, id: String) {
        prefs(context).edit { putString("water_habit", id) }
        changed()
    }

    /** Whether the water of the Food tab and the Water habit are kept the same. On, since this is what links them. */
    fun waterLinked(context: Context): Boolean = prefs(context).getBoolean("water_link", true)

    fun setWaterLinked(context: Context, on: Boolean) {
        prefs(context).edit { putBoolean("water_link", on) }
        changed()
    }

    /** Set once the old custom trackers have become habits. */
    fun trackersMigrated(context: Context): Boolean = prefs(context).getBoolean("trackers_migrated", false)

    fun setTrackersMigrated(context: Context) {
        prefs(context).edit { putBoolean("trackers_migrated", true) }
    }

    /** The Sunday-evening week report: off until you switch it on, at [weeklyMinute] on Sundays (19:00 unless changed). */
    fun weeklyReport(context: Context): Boolean = prefs(context).getBoolean("weekly_report", false)

    fun setWeeklyReport(context: Context, on: Boolean) {
        prefs(context).edit { putBoolean("weekly_report", on) }
        changed()
    }

    fun weeklyMinute(context: Context): Int = prefs(context).getInt("weekly_at", 19 * 60)

    fun setWeeklyMinute(context: Context, minute: Int) {
        prefs(context).edit { putInt("weekly_at", minute.coerceIn(0, 1439)) }
        changed()
    }

    /** Whether the calories burned on a day also come from Health Connect, or from your steps when it has none (off until you switch it on). */
    fun autoBurned(context: Context): Boolean = prefs(context).getBoolean("auto_burned", false)

    fun setAutoBurned(context: Context, on: Boolean) {
        prefs(context).edit { putBoolean("auto_burned", on) }
        changed()
    }

    /** Active calories Health Connect reported for a day, or 0. */
    fun healthKcal(context: Context, date: String): Int = prefs(context).getInt("burned_hc_$date", 0)

    fun setHealthKcal(context: Context, date: String, kcal: Int) {
        prefs(context).edit { if (kcal <= 0) remove("burned_hc_$date") else putInt("burned_hc_$date", kcal.coerceAtMost(20_000)) }
        changed()
    }

    /** The calories burned that count on [date]: what you typed, else (when switched on) Health Connect's number, else an estimate from [steps]. */
    fun burnedFor(context: Context, date: String, steps: Int, kg: Double): BurnedMath.Burned {
        val auto = autoBurned(context)
        return BurnedMath.pick(burnedKcal(context, date), if (auto) healthKcal(context, date) else 0, if (auto) steps else 0, kg)
    }

    fun waterGoalMl(context: Context): Int = prefs(context).getInt("water_goal", FoodStats.DEFAULT_WATER_GOAL_ML)
    fun glassMl(context: Context): Int = prefs(context).getInt("glass_ml", 250)

    fun setWater(context: Context, goalMl: Int, glassMl: Int) {
        prefs(context).edit { putInt("water_goal", goalMl.coerceIn(500, 10_000)); putInt("glass_ml", glassMl.coerceIn(50, 2_000)) }
        changed()
    }

    /** Whether a supplement with a time rings a reminder at that time (off until you switch it on). */
    fun suppReminders(context: Context): Boolean = prefs(context).getBoolean("supp_reminders", false)

    fun setSuppReminders(context: Context, on: Boolean) {
        prefs(context).edit { putBoolean("supp_reminders", on) }
        changed()
    }

    /** The foods you marked as shakes ([FoodRef] texts), and the one the shaker button logs. */
    fun shakeRefs(context: Context): Set<String> = prefs(context).getStringSet("shake_refs", emptySet()) ?: emptySet()
    fun shakeRef(context: Context): String = prefs(context).getString("shake_ref", "") ?: ""

    fun setShake(context: Context, ref: String) {
        val all = shakeRefs(context).toMutableSet()
        if (ref.isNotEmpty()) all += ref
        prefs(context).edit { putStringSet("shake_refs", all); putString("shake_ref", ref) }
        changed()
    }

    fun removeShake(context: Context, ref: String) {
        val all = shakeRefs(context).toMutableSet().also { it.remove(ref) }
        val current = shakeRef(context).let { if (it == ref) all.firstOrNull() ?: "" else it }
        prefs(context).edit { putStringSet("shake_refs", all); putString("shake_ref", current) }
        changed()
    }

    fun weightGoalKg(context: Context): Double = prefs(context).getFloat("weight_goal", 0f).toDouble()

    fun setWeightGoal(context: Context, kg: Double) {
        prefs(context).edit { putFloat("weight_goal", kg.coerceAtLeast(0.0).toFloat()) }
        changed()
    }

    /** When the fast that is running started (epoch milliseconds), or 0 when none is running. */
    fun fastStartMs(context: Context): Long = prefs(context).getLong("fast_start", 0L)
    fun fastGoalHours(context: Context): Int = prefs(context).getInt("fast_goal", 16)

    fun setFast(context: Context, startMs: Long, goalHours: Int) {
        prefs(context).edit { putLong("fast_start", startMs); putInt("fast_goal", goalHours.coerceIn(1, 72)) }
        changed()
    }
}
