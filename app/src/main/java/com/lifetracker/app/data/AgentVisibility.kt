package com.lifetracker.app.data

import android.content.Context

/** The parts of the app the assistant may read and change. Each can be switched off; an area that is off is left out of what it is sent. */
enum class AgentArea(val key: String, val label: String, val hint: String) {
    HABITS("habits", "Habits", "Your habits and their checks"),
    FOOD("food", "Food and water", "Meals, calories and water"),
    TIMELINE("timeline", "Timeline", "What you did and when"),
    MONEY("money", "Money", "Entries, people, books, budgets, saved items"),
    MEDIA("media", "Shows and reading", "Recently watched and read titles (read only)"),
    DEVICE("phone", "Steps, sleep and phone", "Steps, sleep, screen time, calls and charging (read only)"),
    PLACES("places", "Places and trips", "Where you were, trips and place goals; it can also add places and goals"),
    RULES("rules", "Rules", "The rules that run by themselves; it can also make, switch and delete them"),
}

object AgentVisibility {
    private const val PREFS = "agent_access"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isOn(context: Context, area: AgentArea): Boolean = prefs(context).getBoolean(area.key, true)

    fun set(context: Context, area: AgentArea, on: Boolean) {
        prefs(context).edit().putBoolean(area.key, on).apply()
    }

    fun off(context: Context): List<AgentArea> = AgentArea.values().filter { !isOn(context, it) }

    /** The areas that are off, as words for the prompt ("Money, Timeline"); "" when everything is on. */
    fun offLabels(context: Context): String = off(context).joinToString(", ") { it.label }

    /** The area a tool belongs to; null for tools that touch none (the notes about you). */
    fun areaOf(tool: String): AgentArea? = when {
        tool.startsWith("money_") -> AgentArea.MONEY
        tool.startsWith("habit_") -> AgentArea.HABITS
        tool.startsWith("food_") || tool.startsWith("water_") || tool.startsWith("weight_") || tool == "supplement_taken" -> AgentArea.FOOD
        tool.startsWith("timeline_") || tool.startsWith("activity_") -> AgentArea.TIMELINE
        tool.startsWith("place_") || tool.startsWith("goal_") -> AgentArea.PLACES
        tool.startsWith("rule_") -> AgentArea.RULES
        else -> null
    }

    /** The area a lookup reads. */
    fun areaOfLookup(what: String): AgentArea? = when (what) {
        "money", "entries" -> AgentArea.MONEY
        "timeline" -> AgentArea.TIMELINE
        "food" -> AgentArea.FOOD
        "habits" -> AgentArea.HABITS
        else -> AgentSenses.areaOfLookup(what)
    }

    fun offMessage(area: AgentArea) = "${area.label} is turned off for the assistant (chat list → What it can see)."

    /** Why [tool] may not run, or null when its area is on. */
    fun blocked(context: Context, tool: String): String? = areaOf(tool)?.takeIf { !isOn(context, it) }?.let { offMessage(it) }
}
