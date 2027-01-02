package com.lifetracker.app.notes

import com.lifetracker.app.data.BudgetAlertRules
import com.lifetracker.app.data.EntryDao
import com.lifetracker.app.data.FoodDao
import com.lifetracker.app.data.HabitDao
import com.lifetracker.app.data.HabitStats
import com.lifetracker.app.data.MoneyBudgets
import com.lifetracker.app.data.MoneyDao
import com.lifetracker.app.data.agentNum
import com.lifetracker.app.habits.HabitRecord
import com.lifetracker.app.habits.Nudge
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

/** Which notes are switched on, and which parts of the app they may look at. */
data class NotesWanted(
    val budget: Boolean,
    val evening: Boolean,
    val habits: Boolean = true,
    val food: Boolean = true,
    val log: Boolean = true,
    val money: Boolean = true,
    /** The open money book ("" = the main one), the day its month starts, and the currency sign of the main book. */
    val ledger: String = "",
    val startDay: Int = 1,
    val currency: String = "",
)

/**
 * The notes Kairos brings up by itself: a budget warning, and in the evening what is still missing from the day. They are worked
 * out on this computer, with no AI, and come only while Kairos is running. What was already said is kept in [state].
 */
class PcNotes(
    private val money: MoneyDao,
    private val habits: HabitDao,
    private val food: FoodDao,
    private val entries: EntryDao,
    private val state: File,
    private val now: () -> LocalDateTime = LocalDateTime::now,
) {
    suspend fun due(wanted: NotesWanted): List<Nudge> {
        val at = now()
        val kept = read()
        var evening = kept.optString("evening")
        var alerted = kept.optJSONArray("alerted")?.let { a -> (0 until a.length()).map { a.optString(it) }.toSet() }.orEmpty()
        val out = ArrayList<Nudge>()

        if (wanted.budget && wanted.money) {
            val book = money.observeLedgers().first().firstOrNull { it.id == wanted.ledger }
            val id = book?.id.orEmpty()
            val categories = money.allCategories()
            val overview = MoneyBudgets.overview(
                money.allBudgets().filter { it.ledgerId == id }, money.allEntries().filter { it.ledgerId == id }, categories, at.toLocalDate(), wanted.startDay,
            )
            // Each book and each budget month is warned about on its own.
            val month = "$id:${overview.start}"
            val sign = book?.currency ?: wanted.currency
            val alerts = BudgetAlertRules.budgetAlerts(
                overview, { category -> categories.firstOrNull { it.id == category }?.name ?: "A category" },
                BudgetAlertRules.alertedKeys(alerted, month),
            ) { sign + agentNum(it) }
            alerts.forEach { out += Nudge("Budget", it.text) }
            alerted = alerted + alerts.map { BudgetAlertRules.stamp(month, it.key) }
        }

        val today = at.toLocalDate()
        if (wanted.evening && at.hour >= EVENING_HOUR && evening != today.toString()) {
            val missing = missing(wanted, today)
            if (missing.isNotEmpty()) out += Nudge("Before the day ends", missing.joinToString(" "))
            evening = today.toString()
        }

        if (evening != kept.optString("evening") || out.isNotEmpty()) write(evening, alerted)
        return out
    }

    private suspend fun missing(wanted: NotesWanted, today: LocalDate): List<String> {
        val lines = ArrayList<String>()
        if (wanted.habits) {
            val completions = habits.allCompletions().groupBy { it.habitId }
            val open = habits.allHabits()
                .filter { it.deletedAt == 0L && !it.archived && it.kind != HabitStats.KIND_RELAPSE }
                .sortedBy { it.sortOrder }
                .filter { habit ->
                    val rules = HabitRecord.of(habit, completions[habit.id].orEmpty(), today).rules
                    !rules.tracking && !rules.isPaused(today) && rules.isScheduled(today) && !rules.isCompleted(today) && !rules.isCovered(today)
                }
            if (open.isNotEmpty()) {
                val more = if (open.size > NAMED) " and ${open.size - NAMED} more" else ""
                lines += "Habits left: ${open.take(NAMED).joinToString { it.name }}$more."
            }
        }
        if (wanted.food && food.mealsBetweenOnce(today.toString(), today.toString()).isEmpty()) lines += "No food logged today."
        if (wanted.log && entries.between(today.toString(), today.toString()).isEmpty()) lines += "Nothing in your log today."
        return lines
    }

    private fun read(): JSONObject = runCatching { JSONObject(state.readText()) }.getOrNull() ?: JSONObject()

    private fun write(evening: String, alerted: Set<String>) {
        runCatching {
            state.absoluteFile.parentFile?.mkdirs()
            // Only the newest ones: old months are never asked about again.
            state.writeText(JSONObject().put("evening", evening).put("alerted", JSONArray(alerted.toList().takeLast(KEPT))).toString())
        }
    }

    private companion object {
        const val EVENING_HOUR = 21
        const val NAMED = 5
        const val KEPT = 200
    }
}
