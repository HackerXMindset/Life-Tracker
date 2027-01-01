package com.lifetracker.app.search

import com.lifetracker.app.data.ActivityDao
import com.lifetracker.app.data.ActivityTypeDao
import com.lifetracker.app.data.EntryDao
import com.lifetracker.app.data.FoodDao
import com.lifetracker.app.data.HabitDao
import com.lifetracker.app.data.MoneyDao
import com.lifetracker.app.data.PlanDao
import com.lifetracker.app.desktop.Tab
import com.lifetracker.app.desktop.TrackingText
import com.lifetracker.app.plan.Activities
import com.lifetracker.app.timeline.DayEdit
import com.lifetracker.app.timeline.DayEdits
import com.lifetracker.app.timeline.DayLoader
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

/** What can be found, in the order results are shown. [tab] is the page a result opens. */
enum class HitKind(val label: String, val tab: Tab) {
    Log("Your log", Tab.Timeline),
    Todo("To-dos", Tab.Timeline),
    Note("Notes", Tab.Timeline),
    Computer("Programs and websites", Tab.Timeline),
    Food("Food", Tab.Food),
    Money("Money", Tab.Money),
    Habit("Habits", Tab.Habits),
}

/** One thing found. [date] is null for what belongs to no day. */
data class Hit(val kind: HitKind, val date: LocalDate?, val title: String, val detail: String = "")

/** The results, newest first within each kind, and the kinds that had more than are shown. */
data class Found(val hits: List<Hit> = emptyList(), val more: Set<HitKind> = emptySet())

object SearchText {
    const val SHORTEST = 2

    fun words(query: String): List<String> = query.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }

    /** True when every word is somewhere in one of the fields, in any order. */
    fun matches(words: List<String>, vararg fields: String?): Boolean =
        words.isNotEmpty() && words.all { word -> fields.any { it != null && it.lowercase().contains(word) } }

    /** [word] as a LIKE pattern with `\` as the escape, so % and _ are only themselves. */
    fun like(word: String): String = "%" + word.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
}

/** Searches everything kept on this computer. Deleted things and hidden time are never found. */
class Searcher(
    private val entries: EntryDao,
    private val plan: PlanDao,
    private val food: FoodDao,
    private val money: MoneyDao,
    private val habits: HabitDao,
    private val activity: ActivityDao,
    private val days: DayLoader,
    private val activityTypes: ActivityTypeDao? = null,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    suspend fun find(query: String, kinds: Set<HitKind>, edits: List<DayEdit> = emptyList(), currency: String = ""): Found {
        val words = SearchText.words(query)
        if (words.sumOf { it.length } < SearchText.SHORTEST) return Found()
        val hits = ArrayList<Hit>()

        if (HitKind.Log in kinds) {
            val known = activityTypes?.let { Activities.from(it.observeAll().first()) } ?: Activities.ALL
            entries.all().forEach { e ->
                val activityName = Activities.byId(e.category, known).name
                if (SearchText.matches(words, e.title, e.note, activityName)) {
                    val time = clock(e.startMinute) + (e.endMinute?.let { "–" + clock(it) } ?: "")
                    hits.add(Hit(HitKind.Log, date(e.date), e.title, listOf(time, activityName, e.note).filter { it.isNotBlank() }.joinToString(" · ")))
                }
            }
        }
        if (HitKind.Todo in kinds) {
            plan.allTodos().filter { SearchText.matches(words, it.text, it.project) }.forEach {
                hits.add(Hit(HitKind.Todo, it.date?.let(::date), it.text, if (it.done) "Done" else "Open"))
            }
        }
        // A habit's notes are found under Habits, everything else under Notes.
        if (HitKind.Note in kinds || HitKind.Habit in kinds) {
            plan.allNotes().filter { it.deletedAt == 0L && SearchText.matches(words, it.text) }.forEach {
                val kind = if (it.habitId.isEmpty()) HitKind.Note else HitKind.Habit
                if (kind in kinds) hits.add(Hit(kind, date(it.date), it.text, if (kind == HitKind.Habit) "Habit note" else ""))
            }
        }
        if (HitKind.Habit in kinds) {
            habits.allHabits().filter { it.deletedAt == 0L && SearchText.matches(words, it.name) }.forEach {
                hits.add(Hit(HitKind.Habit, null, it.name, if (it.archived) "Archived habit" else "Habit"))
            }
        }
        if (HitKind.Food in kinds) {
            food.allMeals().filter { SearchText.matches(words, it.name) }.sortedByDescending { it.minuteOfDay }.forEach {
                hits.add(Hit(HitKind.Food, date(it.date), it.name, "${it.mealType} · ${it.grams.roundToInt()} g · ${it.kcal.roundToInt()} kcal"))
            }
        }
        if (HitKind.Money in kinds) {
            val categories = money.allCategories().associate { it.id to it.name }
            money.allEntries().forEach {
                val category = categories[it.categoryId].orEmpty()
                val amount = if (it.amount % 1.0 == 0.0) it.amount.toLong().toString() else it.amount.toString()
                if (SearchText.matches(words, it.name, it.note, it.person, it.tags, category, amount)) {
                    val title = it.name.ifBlank { category.ifBlank { "Money entry" } }
                    hits.add(Hit(HitKind.Money, date(it.date), title, listOf(currency + amount, category, it.person, it.note).filter { s -> s.isNotBlank() }.joinToString(" · ")))
                }
            }
        }
        if (HitKind.Computer in kinds) hits.addAll(onComputer(words, edits))

        val byKind = hits.groupBy { it.kind }
        return Found(
            hits = HitKind.entries.flatMap { kind ->
                byKind[kind].orEmpty().sortedByDescending { it.date ?: LocalDate.MIN }.take(PER_KIND)
            },
            more = byKind.filterValues { it.size > PER_KIND }.keys,
        )
    }

    /**
     * Programs and websites: the database says which days can match, then those days are read the way the Timeline shows them, so
     * what was hidden there stays hidden here.
     */
    private suspend fun onComputer(words: List<String>, edits: List<DayEdit>): List<Hit> {
        val like = SearchText.like(words.maxBy { it.length })
        val dates = (activity.programStartsLike(like, ROWS) + activity.siteStartsLike(like, ROWS))
            .map { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
            .distinct()
            .sortedDescending()
        val out = ArrayList<Hit>()
        for (day in dates.take(DAYS)) {
            DayEdits.apply(days.load(day, null), edits)
                .filter { SearchText.matches(words, it.name, it.title) }
                .groupBy { it.name.lowercase() }
                .values
                .sortedByDescending { list -> list.sumOf { it.durationMs } }
                .forEach { list ->
                    val longest = list.filter { !it.title.isNullOrBlank() }.maxByOrNull { it.durationMs }?.title
                    val detail = listOfNotNull(TrackingText.duration(list.sumOf { it.durationMs }), longest).joinToString(" · ")
                    out.add(Hit(HitKind.Computer, day, list.first().name, detail))
                }
            // One more than is shown, so "there is more" is said.
            if (out.size > PER_KIND) break
        }
        return out
    }

    private fun date(text: String): LocalDate? = runCatching { LocalDate.parse(text) }.getOrNull()

    private fun clock(minute: Int): String = "%02d:%02d".format(minute / 60, minute % 60)

    companion object {
        const val PER_KIND = 30
        private const val ROWS = 2_000
        private const val DAYS = 60
    }
}
