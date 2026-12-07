package com.lifetracker.app.data

import android.content.Context
import org.json.JSONArray

/**
 * A short list of notes about you that the assistant reads every time (a nickname, a usual meal, a unit, who someone is), so you do not
 * have to explain again. You edit it in the assistant tab (chat list → About you); the assistant can suggest notes, and you confirm each
 * one like any other action. Kept in its own small settings file, so the one backup takes it along.
 */
object AgentAbout {
    const val MAX_FACTS = 25
    const val MAX_LEN = 140
    private const val PREFS = "agent_about"
    private const val KEY = "facts"

    private fun fold(s: String) = TrackerMigration.fold(s)

    fun list(context: Context): List<String> {
        val text = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        val arr = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
    }

    fun save(context: Context, facts: List<String>) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, JSONArray(facts).toString()).apply()
    }

    /** A note on one line, no longer than [MAX_LEN]. */
    fun clean(fact: String): String = fact.trim().replace(Regex("\\s+"), " ").take(MAX_LEN).trim()

    /** The list with [fact] added; throws [AgentException] (in words) when it is empty, already there or the list is full. */
    fun with(facts: List<String>, fact: String): List<String> {
        val f = clean(fact)
        if (f.isEmpty()) throw AgentException("The note is empty.")
        if (facts.any { fold(it) == fold(f) }) throw AgentException("That note is already there.")
        if (facts.size >= MAX_FACTS) throw AgentException("The notes are full ($MAX_FACTS). Remove one first.")
        return facts + f
    }

    /** The list without the note that [wanted] names (the same words, or part of them), and the note that went; null when none matched. */
    fun without(facts: List<String>, wanted: String): Pair<List<String>, String?> {
        val w = fold(wanted)
        if (w.isEmpty()) return facts to null
        val hit = facts.firstOrNull { fold(it) == w } ?: facts.firstOrNull { w.length >= 3 && fold(it).contains(w) } ?: return facts to null
        return facts.filter { it != hit } to hit
    }
}
