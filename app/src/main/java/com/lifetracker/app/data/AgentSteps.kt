package com.lifetracker.app.data

import java.time.LocalDate
import org.json.JSONObject

/**
 * Jobs that take several steps ("copy the sleep from the Timeline into the Sleep habit where it is missing"): the assistant says what
 * comes next, the app shows it what the confirmed actions did and asks again, up to [MAX_STEPS] times. Pure, so it can be tested.
 */
object AgentSteps {
    /** The most automatic follow-up turns after one message of the user. */
    const val MAX_STEPS = 8

    /** The most days one habit_set_many may change. */
    const val MAX_DAYS = 62

    /** What the assistant is told when it is asked again after its actions ran. */
    fun continuation(m: ChatMessage): String {
        val ran = m.actions.filter { it.status != AgentAction.REPLACED }.joinToString("\n") { a ->
            val state = when (a.status) {
                AgentAction.DONE -> "done" + a.result.takeIf { it.isNotBlank() }?.let { ": " + it.take(160) }.orEmpty()
                AgentAction.FAILED -> "FAILED: " + a.result.take(160)
                AgentAction.SKIPPED -> "the user skipped it"
                AgentAction.UNDONE -> "done, then undone"
                else -> "not run"
            }
            "- ${a.summary.take(160)} -> $state"
        }
        return "(Automatic next step, not a new message from the user.) The actions you proposed ran:\n" + ran.ifEmpty { "- (none)" } +
            "\nYou said what comes next: \"${m.next.take(300)}\". Do it now: return the next actions (or lookups). If a step failed, fix it or say why. " +
            "Put in \"next\" what still remains after those, or leave it empty when the job is finished."
    }

    /** Whether to ask again after [m]: it named a next step, nothing waits for a yes, and the user did not skip anything. */
    fun shouldContinue(m: ChatMessage, steps: Int): Boolean =
        m.next.isNotBlank() && m.actions.none { it.pending } && m.actions.none { it.status == AgentAction.SKIPPED || it.status == AgentAction.REPLACED } && steps < MAX_STEPS

    /** The days of a habit_set_many as date to total, checked; throws an [AgentException] saying what is wrong. */
    fun habitDays(a: JSONObject, today: LocalDate): List<Pair<String, Double>> {
        val list = a.optJSONArray("days") ?: throw AgentException("It did not give the days.")
        if (list.length() == 0) throw AgentException("It did not give any day.")
        if (list.length() > MAX_DAYS) throw AgentException("That is more than $MAX_DAYS days at once. Do it in parts.")
        val out = LinkedHashMap<String, Double>()
        for (i in 0 until list.length()) {
            val o = list.optJSONObject(i) ?: throw AgentException("A day is not written as {date, total}.")
            val raw = o.optString("date")
            val date = runCatching { LocalDate.parse(raw) }.getOrNull() ?: throw AgentException("\"$raw\" is not a date I can read.")
            if (date.isAfter(today)) throw AgentException("$date has not come yet.")
            if (!o.has("total") || o.isNull("total")) throw AgentException("$date has no total.")
            val total = o.optDouble("total", Double.NaN)
            if (total.isNaN() || total < 0 || total > 100_000) throw AgentException("$date has a total I cannot use.")
            out[date.toString()] = total
        }
        return out.entries.map { it.key to it.value }.sortedBy { it.first }
    }

    /** The card line for a habit_set_many: how many days, and the first few. */
    fun habitDaysLine(habit: String, days: List<Pair<String, Double>>): String {
        fun n(v: Double) = AgentAnalysis.fmt(v)
        val shown = days.take(6).joinToString(", ") { (d, v) -> "${LocalDate.parse(d).let { it.dayOfMonth.toString() + " " + it.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH) }} ${n(v)}" }
        return "Set $habit for ${days.size} day${if (days.size == 1) "" else "s"}: $shown" + if (days.size > 6) ", and ${days.size - 6} more" else ""
    }
}
