package com.lifetracker.app.ask

import com.lifetracker.app.data.ActivityTypeDao
import com.lifetracker.app.data.DeviceDay
import com.lifetracker.app.data.EntryDao
import com.lifetracker.app.data.FoodDao
import com.lifetracker.app.data.HabitDao
import com.lifetracker.app.data.HabitStats
import com.lifetracker.app.data.KIND_EXPENSE
import com.lifetracker.app.data.KIND_INCOME
import com.lifetracker.app.data.MoneyDao
import com.lifetracker.app.data.PlanDao
import com.lifetracker.app.habits.HabitRecord
import com.lifetracker.app.plan.Activities
import com.lifetracker.app.timeline.CategoryRules
import com.lifetracker.app.timeline.DayEdit
import com.lifetracker.app.timeline.DayEdits
import com.lifetracker.app.timeline.DayLoader
import com.lifetracker.app.timeline.DayView
import com.lifetracker.app.timeline.categoryTotals
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

/** The kinds of record that can be sent with a question. Money starts unticked. */
enum class AskPart(val label: String, val onAtFirst: Boolean) {
    Computer("Time on this computer", true),
    Log("Your log, to-dos and notes", true),
    Habits("Habits", true),
    Food("Food and water", true),
    Phone("Phone totals (steps, screen time)", true),
    Money("Money", false),
}

/**
 * The short names ("#t1") given to records in what is sent, so that a change can say which one it means. They are made fresh for
 * each question and mean nothing afterwards. The letter is the kind: t log entry, d to-do, m money entry, f meal, a remembered fact.
 */
class Refs {
    private val ids = HashMap<String, String>()
    private val counts = HashMap<Char, Int>()

    fun of(kind: Char, id: String): String {
        val n = (counts[kind] ?: 0) + 1
        counts[kind] = n
        return "#$kind$n".also { ids[it] = id }
    }

    /** The record [ref] stands for, if it is one of [kind]. */
    fun id(ref: String, kind: Char): String? {
        val clean = "#" + ref.trim().removePrefix("#").lowercase()
        return if (clean.getOrNull(1) == kind) ids[clean] else null
    }
}

/** Writes the chosen records of the last days as plain text, newest day first. This is the whole of what is sent about you. */
class AskData(
    private val entries: EntryDao,
    private val plan: PlanDao,
    private val food: FoodDao,
    private val money: MoneyDao,
    private val habits: HabitDao,
    private val days: DayLoader,
    private val activityTypes: ActivityTypeDao? = null,
) {
    suspend fun write(
        parts: Set<AskPart>,
        today: LocalDate,
        count: Int,
        rules: CategoryRules = CategoryRules(),
        edits: List<DayEdit> = emptyList(),
        phone: Map<String, DeviceDay> = emptyMap(),
        currency: String = "",
        refs: Refs = Refs(),
        about: List<Fact> = emptyList(),
    ): String {
        val from = today.minusDays(count - 1L)
        val dates = (0L until count).map { today.minusDays(it) }
        val known = activityTypes?.let { Activities.from(it.observeAll().first()) } ?: Activities.ALL
        val lines = LinkedHashMap<LocalDate, MutableList<String>>()
        dates.forEach { lines[it] = ArrayList() }
        fun add(date: String, line: String) {
            val day = runCatching { LocalDate.parse(date) }.getOrNull() ?: return
            lines[day]?.add(line)
        }

        if (AskPart.Computer in parts) {
            for (date in dates) {
                // Names only: window titles and page titles are never sent.
                val segments = DayEdits.apply(days.load(date, null), edits)
                if (segments.isEmpty()) continue
                val total = segments.sumOf { it.durationMs }
                lines.getValue(date).add("On the computer: ${minutes(total)}")
                lines.getValue(date).add("  By kind: " + categoryTotals(segments, rules).joinToString { "${it.first.name} ${minutes(it.second)}" })
                lines.getValue(date).add("  Programs: " + DayView.programTotals(segments).take(TOP).joinToString { "${it.name} ${minutes(it.ms)}" })
                val sites = DayView.siteTotals(segments).take(TOP)
                if (sites.isNotEmpty()) lines.getValue(date).add("  Websites: " + sites.joinToString { "${it.name} ${minutes(it.ms)}" })
            }
        }
        val upcoming = ArrayList<String>()
        if (AskPart.Log in parts) {
            entries.between(from.toString(), today.toString()).sortedBy { it.startMinute }.forEach { e ->
                val time = clock(e.startMinute) + (e.endMinute?.let { "-" + clock(it) } ?: "")
                val note = if (e.note.isBlank()) "" else " (${one(e.note)})"
                add(e.date, "Logged $time ${Activities.byId(e.category, known).name}: ${one(e.title)}$note ${refs.of('t', e.id.toString())}")
            }
            plan.allTodos().forEach { t ->
                val date = t.date ?: return@forEach
                if (date in from.toString()..today.toString()) {
                    add(date, "To-do (${if (t.done) "done" else "open"}): ${one(t.text)} ${refs.of('d', t.id)}")
                } else if (!t.done && date > today.toString() && upcoming.size < TOP) {
                    upcoming.add("To-do on $date: ${one(t.text)} ${refs.of('d', t.id)}")
                }
            }
            plan.allNotes().filter { it.deletedAt == 0L && it.habitId.isEmpty() }.forEach { add(it.date, "Note: ${one(it.text)}") }
        }
        if (AskPart.Food in parts) {
            food.mealsBetweenOnce(from.toString(), today.toString()).groupBy { it.date }.forEach { (date, meals) ->
                add(date, "Ate: " + meals.joinToString { "${one(it.name)} ${it.grams.roundToInt()} g ${refs.of('f', it.id)}" })
                add(date, "  Total ${meals.sumOf { it.kcal }.roundToInt()} kcal, protein ${meals.sumOf { it.protein }.roundToInt()} g")
            }
            food.allWater().filter { it.ml > 0 }.forEach { add(it.date, "Water: ${it.ml} ml") }
        }
        if (AskPart.Money in parts) {
            val categories = money.allCategories().associate { it.id to it.name }
            val kinds = listOf("spent", "received", "moved")
            money.allEntries().filter { it.date >= from.toString() && it.date <= today.toString() }.forEach { e ->
                val what = listOf(e.name, categories[e.categoryId].orEmpty(), e.note).filter { it.isNotBlank() }.joinToString(", ") { one(it) }
                add(e.date, "Money ${kinds.getOrElse(e.kind) { "entry" }}: $currency${amount(e.amount)} $what".trimEnd() + " " + refs.of('m', e.id))
            }
        }
        if (AskPart.Phone in parts) {
            dates.forEach { date ->
                val day = phone[date.toString()] ?: return@forEach
                val by = day.byActivity.entries.joinToString { "${Activities.byId(it.key, known).name} ${it.value} min" }
                add(date.toString(), "Phone: ${day.steps} steps, ${day.activeMinutes} min on screen" + if (by.isEmpty()) "" else " ($by)")
            }
        }

        // The names a change may use come first, so they are never the part that is cut.
        val out = StringBuilder()
        if (about.isNotEmpty()) {
            out.appendLine("About the person (told or approved by them):")
            about.forEach { out.appendLine("- ${one(it.text)} ${refs.of('a', it.id)}") }
        }
        if (AskPart.Log in parts) {
            out.appendLine("Activities: " + known.filter { !it.archived }.joinToString { one(it.name) })
            upcoming.forEach { out.appendLine(it) }
        }
        if (AskPart.Money in parts) {
            val categories = money.allCategories().filter { !it.archived }.sortedBy { it.sortOrder }
            listOf("Spending categories" to KIND_EXPENSE, "Income categories" to KIND_INCOME).forEach { (label, kind) ->
                val names = categories.filter { it.kind == kind }.joinToString { one(it.name) }
                if (names.isNotEmpty()) out.appendLine("$label: $names")
            }
            val accounts = money.allAccounts().filter { !it.archived }.joinToString { one(it.name) }
            if (accounts.isNotEmpty()) out.appendLine("Accounts: $accounts")
        }
        if (AskPart.Habits in parts) {
            val completions = habits.allCompletions().groupBy { it.habitId }
            val list = habits.allHabits().filter { it.deletedAt == 0L && !it.archived }.sortedBy { it.sortOrder }
            if (list.isNotEmpty()) {
                out.appendLine("Habits over these $count days:")
                list.forEach { habit ->
                    val record = HabitRecord.of(habit, completions[habit.id].orEmpty(), today)
                    val counted = if (habit.kind != HabitStats.KIND_COUNTED) "" else {
                        " (counted in ${one(habit.unitLabel).ifEmpty { "times" }}, goal ${amount(habit.target)}, today ${amount(record.counts[today] ?: 0.0)})"
                    }
                    val period = dates.filter { !it.isBefore(record.rules.startedAt) }
                    if (habit.kind == HabitStats.KIND_RELAPSE) {
                        val slips = period.filter { record.counts[it] != null }
                        out.appendLine("- ${one(habit.name)} (something to avoid): slipped on ${slips.size} of ${period.size} days" + daysList(slips))
                    } else {
                        val done = period.filter { record.rules.isCompleted(it) }
                        out.appendLine("- ${one(habit.name)}$counted: done on ${done.size} of ${period.size} days" + daysList(done))
                    }
                }
            }
        }
        for ((date, list) in lines) {
            if (list.isEmpty()) continue
            val block = "\n$date (${date.dayOfWeek.name.take(3).lowercase()})\n" + list.joinToString("\n") + "\n"
            if (out.length + block.length > LIMIT) {
                out.append("\nOlder days are left out to keep this short enough.\n")
                break
            }
            out.append(block)
        }
        return out.toString().trim()
    }

    private fun daysList(days: List<LocalDate>): String = if (days.isEmpty()) "" else " (" + days.sorted().joinToString { it.toString().takeLast(5) } + ")"

    private fun minutes(ms: Long): String = "${ms / 60_000} min"

    private fun clock(minute: Int): String = "%02d:%02d".format(minute / 60, minute % 60)

    private fun amount(value: Double): String = if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()

    /** One line, and not a long one. */
    private fun one(text: String): String = text.replace(Regex("\\s+"), " ").trim().take(ONE)

    companion object {
        const val LIMIT = 40_000
        private const val TOP = 8
        private const val ONE = 200
    }
}
