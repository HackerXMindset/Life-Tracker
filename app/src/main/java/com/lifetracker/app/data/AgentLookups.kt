package com.lifetracker.app.data

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

/** A period the assistant wants to see that its normal view does not hold: [what] is money, timeline, food or habits. */
data class AgentLookup(
    val what: String, val from: String, val to: String, val query: String = "", val filter: EntryFilter = EntryFilter(),
    /** For a "series" analysis: the metrics to compare (see [AgentSenses.METRIC_HELP]). */
    val metrics: List<String> = emptyList(),
)

/** Totals for a stretch of time, written as text for the assistant. Pure, so it can be tested. */
object AgentLookups {
    val KINDS = setOf("money", "timeline", "food", "habits", "entries", "find") + AgentSenses.KINDS
    const val MAX_DAYS = 800L

    /** The lookup if it names a known kind and a sane date range; null otherwise. An "entries" search may leave the dates out (all time). */
    fun clean(l: AgentLookup, today: LocalDate = LocalDate.now()): AgentLookup? {
        val what = l.what.trim().lowercase(Locale.ROOT)
        if (what !in KINDS) return null
        if (what == "entries") {
            val from = if (l.from.isBlank()) LocalDate.of(2000, 1, 1) else runCatching { LocalDate.parse(l.from.trim()) }.getOrNull() ?: return null
            val to = if (l.to.isBlank()) today else runCatching { LocalDate.parse(l.to.trim()) }.getOrNull() ?: return null
            if (to.isBefore(from)) return null
            return AgentLookup(what, from.toString(), to.toString(), l.query.trim().take(60), l.filter.copy(from = "", to = "", query = ""))
        }
        if (what == "find") {
            // Words to find across everything; the dates may be left out (all time).
            val query = l.query.trim().take(120)
            if (AgentSearch.parse(query).isEmpty) return null
            val from = if (l.from.isBlank()) LocalDate.of(2000, 1, 1) else runCatching { LocalDate.parse(l.from.trim()) }.getOrNull() ?: return null
            val to = if (l.to.isBlank()) today else runCatching { LocalDate.parse(l.to.trim()) }.getOrNull() ?: return null
            if (to.isBefore(from)) return null
            return AgentLookup(what, from.toString(), to.toString(), query)
        }
        if (what == "day" || what == "goals") {
            // One date (a day), or none at all (goals are as of now).
            val d = runCatching { LocalDate.parse(l.from.trim()) }.getOrNull() ?: if (what == "goals") today else return null
            return AgentLookup(what, d.toString(), d.toString())
        }
        val from = runCatching { LocalDate.parse(l.from.trim()) }.getOrNull() ?: return null
        val to = runCatching { LocalDate.parse(l.to.trim()) }.getOrNull() ?: return null
        if (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) > MAX_DAYS) return null
        val metrics = if (what == "series") l.metrics.map { it.trim().take(60) }.filter { it.isNotEmpty() }.distinct().take(AgentAnalysis.MAX_METRICS) else emptyList()
        if (what == "series" && metrics.isEmpty()) return null
        return AgentLookup(what, from.toString(), to.toString(), l.query.trim().take(60), metrics = metrics)
    }

    private fun num(n: Double): String = if (n == Math.rint(n) && Math.abs(n) < 1e9) n.toLong().toString() else String.format(Locale.ROOT, "%.1f", n)

    private fun inRange(date: String, from: String, to: String) = date >= from && date <= to

    fun moneyReport(entries: List<MoneyEntryEntity>, mainName: (String) -> String, from: String, to: String): String {
        val rows = entries.filter { inRange(it.date, from, to) && it.kind != KIND_TRANSFER }
        if (rows.isEmpty()) return "MONEY $from to $to: no entries."
        val spent = rows.filter { it.kind == KIND_EXPENSE }
        val earned = rows.filter { it.kind == KIND_INCOME }
        val out = StringBuilder("MONEY $from to $to: spent ${num(spent.sumOf { it.amount })} in ${spent.size} entries, earned ${num(earned.sumOf { it.amount })} in ${earned.size}\n")
        val months = rows.groupBy { it.date.take(7) }.toSortedMap()
        out.append("By month (spent / earned): " + months.entries.joinToString(", ") { (m, list) ->
            "$m ${num(list.filter { it.kind == KIND_EXPENSE }.sumOf { it.amount })} / ${num(list.filter { it.kind == KIND_INCOME }.sumOf { it.amount })}"
        } + "\n")
        val cats = spent.groupBy { mainName(it.categoryId) }.mapValues { e -> e.value.sumOf { it.amount } }.entries.sortedByDescending { it.value }.take(20)
        if (cats.isNotEmpty()) out.append("Spent by category: " + cats.joinToString(", ") { it.key + " " + num(it.value) } + "\n")
        val top = spent.sortedByDescending { it.amount }.take(10)
        if (top.isNotEmpty()) out.append("Biggest expenses: " + top.joinToString("; ") { "${it.date} ${it.name} ${num(it.amount)}" } + "\n")
        return out.toString().trimEnd()
    }

    const val MAX_ROWS = 200

    /**
     * Money entries that match [filter], with their refs so the assistant can change or delete them: how many there are, what they add up to,
     * and the newest [MAX_ROWS] of them.
     */
    fun entriesReport(entries: List<MoneyEntryEntity>, names: MoneyNames, filter: EntryFilter): String {
        val rows = entries.filter { filter.matches(it, names) }.sortedWith(compareByDescending<MoneyEntryEntity> { it.date }.thenByDescending { it.id })
        val label = filter.describe()
        if (rows.isEmpty()) return "ENTRIES ($label): none."
        val income = rows.filter { it.kind == KIND_INCOME }.sumOf { it.amount }
        val spent = rows.filter { it.kind == KIND_EXPENSE }.sumOf { it.amount }
        val out = StringBuilder("ENTRIES ($label): ${rows.size} found, income ${num(income)}, spent ${num(spent)} (ref date kind amount name [category] {account} person tags):\n")
        rows.take(MAX_ROWS).forEach { e ->
            val kind = when (e.kind) { KIND_INCOME -> "income"; KIND_TRANSFER -> "transfer"; else -> "expense" }
            out.append("#${AgentRules.shortRef(e.id)} ${e.date} $kind ${num(e.amount)} ${e.name}")
            if (e.kind != KIND_TRANSFER) out.append(" [${names.category(e.categoryId)}]")
            names.account(e.accountId)?.let { out.append(" {$it}") }
            if (e.person.isNotBlank()) out.append(" person:${e.person}")
            if (e.tags.isNotBlank()) out.append(" tags:${e.tags}")
            out.append('\n')
        }
        if (rows.size > MAX_ROWS) out.append("(only the newest $MAX_ROWS are shown; narrow the filter or the dates)\n")
        return out.toString().trimEnd()
    }

    fun timelineReport(entries: List<EntryEntity>, typeName: (String) -> String, from: String, to: String): String {
        val rows = entries.filter { inRange(it.date, from, to) }
        if (rows.isEmpty()) return "TIMELINE $from to $to: no entries."
        val timed = rows.filter { it.endMinute != null }
        val byType = timed.groupBy { typeName(it.category) }.mapValues { e -> e.value.sumOf { it.endMinute!! - it.startMinute } }.entries.sortedByDescending { it.value }
        val days = rows.map { it.date }.distinct().size
        val out = StringBuilder("TIMELINE $from to $to: ${rows.size} entries on $days days\n")
        if (byType.isNotEmpty()) out.append("Time per activity: " + byType.joinToString(", ") { "${it.key} ${num(it.value / 60.0)} h (${num(it.value / 60.0 / days)} h a logged day)" } + "\n")
        out.append("Newest entries (ref date start-end activity: title):\n")
        rows.sortedWith(compareByDescending<EntryEntity> { it.date }.thenByDescending { it.startMinute }).take(40).forEach { e ->
            out.append("#t${e.id} ${e.date} ${AgentFood.clock(e.startMinute)}${e.endMinute?.let { "-" + AgentFood.clock(it) } ?: ""} ${typeName(e.category)}: ${e.title}\n")
        }
        return out.toString().trimEnd()
    }

    fun foodReport(meals: List<MealEntity>, from: String, to: String): String {
        val rows = meals.filter { inRange(it.date, from, to) }
        if (rows.isEmpty()) return "FOOD $from to $to: no meals."
        val days = rows.map { it.date }.distinct().size
        fun avg(f: (MealEntity) -> Double) = num(rows.sumOf(f) / days)
        val out = StringBuilder("FOOD $from to $to: ${rows.size} meals on $days logged days. Average per logged day: ${avg { it.kcal }} kcal, protein ${avg { it.protein }} g, carbs ${avg { it.carbs }} g, fat ${avg { it.fat }} g\n")
        val common = rows.groupBy { it.name }.mapValues { it.value.size }.entries.sortedByDescending { it.value }.take(10)
        out.append("Most eaten: " + common.joinToString(", ") { "${it.key} x${it.value}" } + "\n")
        out.append("Newest meals (ref date time type name grams kcal):\n")
        rows.sortedWith(compareByDescending<MealEntity> { it.date }.thenByDescending { it.minuteOfDay }).take(40).forEach { m ->
            out.append("#${AgentRules.shortRef(m.id)} ${m.date} ${AgentFood.clock(m.minuteOfDay)} ${m.mealType} ${m.name} ${num(m.grams)} g ${num(Math.round(m.kcal).toDouble())} kcal\n")
        }
        return out.toString().trimEnd()
    }

    /**
     * What the assistant always sees about food: today in full (what was eaten, with grams, calories and macros, and what is left of
     * the goal), the six days before as daily totals, and the newest meals with their refs so they can be edited. [meals] may be older;
     * only the last seven days are used. Everything comes from the app's own numbers.
     */
    fun foodSnapshot(meals: List<MealEntity>, goal: FoodGoalEntity?, today: LocalDate): String {
        fun n(v: Double) = Math.round(v).toString()
        val todayKey = today.toString()
        val from = today.minusDays(6).toString()
        val week = meals.filter { it.date in from..todayKey }
        val mine = week.filter { it.date == todayKey }
        val out = StringBuilder()
        out.append("FOOD today: ${n(mine.sumOf { it.kcal })} kcal eaten, protein ${n(mine.sumOf { it.protein })} g, carbs ${n(mine.sumOf { it.carbs })} g, fat ${n(mine.sumOf { it.fat })} g")
        if (goal != null) {
            out.append(
                "; goal ${n(goal.kcal)} kcal, protein ${n(goal.protein)} g, carbs ${n(goal.carbs)} g, fat ${n(goal.fat)} g" +
                    "; left ${n(goal.kcal - mine.sumOf { it.kcal })} kcal, protein ${n(goal.protein - mine.sumOf { it.protein })} g",
            )
        }
        out.append("\n")
        val days = (0..6).map { today.minusDays(it.toLong()) }
        out.append("FOOD last 7 days (kcal / protein g / carbs g / fat g):\n")
        for (d in days) {
            val key = d.toString()
            val rows = week.filter { it.date == key }
            val label = key + " " + d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Locale.ENGLISH)
            out.append(
                if (rows.isEmpty()) "- $label: nothing logged\n"
                else "- $label: ${n(rows.sumOf { it.kcal })} / ${n(rows.sumOf { it.protein })} / ${n(rows.sumOf { it.carbs })} / ${n(rows.sumOf { it.fat })} (${rows.size} meals)\n",
            )
        }
        val newest = week.sortedWith(compareByDescending<MealEntity> { it.date }.thenByDescending { it.minuteOfDay })
        val shown = newest.filter { it.date == todayKey }.take(30) + newest.filter { it.date == today.minusDays(1).toString() }.take(10)
        if (shown.isNotEmpty()) out.append("Meals of today and yesterday (ref date time type name grams kcal, protein/carbs/fat g):\n")
        shown.forEach { m ->
            out.append("#${AgentRules.shortRef(m.id)} ${m.date} ${AgentFood.clock(m.minuteOfDay)} ${m.mealType} ${m.name} ${n(m.grams)} g ${n(m.kcal)} kcal, ${n(m.protein)}/${n(m.carbs)}/${n(m.fat)}\n")
        }
        return out.toString()
    }

    /** [habits] is name to habit id; days are counted when the habit has any check that day. */
    fun habitReport(habits: List<Pair<String, String>>, completions: List<CompletionEntity>, from: String, to: String): String {
        val rows = completions.filter { inRange(it.date, from, to) && it.count > 0 }
        val span = ChronoUnit.DAYS.between(LocalDate.parse(from), LocalDate.parse(to)) + 1
        val out = StringBuilder("HABITS $from to $to ($span days): days with a check, and total\n")
        for ((name, id) in habits) {
            val mine = rows.filter { it.habitId == id }
            out.append("- $name: ${mine.map { it.date }.distinct().size} days, total ${num(mine.sumOf { it.count })}\n")
        }
        return out.toString().trimEnd()
    }
}
