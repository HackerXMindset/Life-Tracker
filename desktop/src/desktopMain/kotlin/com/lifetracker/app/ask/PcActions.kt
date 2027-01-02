package com.lifetracker.app.ask

import com.lifetracker.app.data.HabitEditor
import com.lifetracker.app.data.HabitEntity
import com.lifetracker.app.data.HabitForm
import com.lifetracker.app.data.HabitStats
import com.lifetracker.app.data.HabitSteps
import com.lifetracker.app.data.FocusCredit
import com.lifetracker.app.data.FoodLogic
import com.lifetracker.app.data.FoodSource
import com.lifetracker.app.data.KIND_EXPENSE
import com.lifetracker.app.data.KIND_INCOME
import com.lifetracker.app.data.KIND_TRANSFER
import com.lifetracker.app.data.KairosDatabase
import com.lifetracker.app.data.MoneyCategoryEntity
import com.lifetracker.app.data.MoneyStats
import com.lifetracker.app.data.PhotoFood
import com.lifetracker.app.data.agentNum
import com.lifetracker.app.data.list
import com.lifetracker.app.data.number
import com.lifetracker.app.data.text
import com.lifetracker.app.food.FoodBoard
import com.lifetracker.app.habits.HabitBoard
import com.lifetracker.app.habits.HabitRecord
import com.lifetracker.app.money.EntryDraft as MoneyDraft
import com.lifetracker.app.money.MoneyBoard
import com.lifetracker.app.plan.Activities
import com.lifetracker.app.plan.Activity
import com.lifetracker.app.plan.ClockText
import com.lifetracker.app.plan.DayPlan
import com.lifetracker.app.plan.EntryDraft as LogDraft
import com.lifetracker.app.timeline.DayModel
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import org.json.JSONObject

/** Takes a saved change back. */
typealias Undo = suspend () -> Unit

/** A change that has been checked and is waiting for a yes. [summary] is written by the app from what will really be saved. */
class Step(val summary: String, val destructive: Boolean, val apply: suspend () -> Undo)

/** Why a change cannot be offered, or could not be saved, in words for the person. */
class Refused(message: String) : Exception(message)

/** What a check needs to know about the question the changes came from. */
class ActionScope(
    val parts: Set<AskPart>,
    val refs: Refs,
    /** The money book new entries go into ("" = the main one) and the sign its amounts are shown with. */
    val ledger: String = "",
    val currency: String = "",
) {
    /** Categories proposed in this same answer, which an entry after them may use: kind and lower-case name. */
    val newCategories = HashSet<Pair<Int, String>>()
}

/**
 * The changes the helper can make on this computer. Each goes through the same code as the buttons of its page, is checked
 * against the records before it is shown, and hands back a way to undo it.
 */
class PcActions(
    private val db: KairosDatabase,
    private val plan: DayPlan,
    private val habits: HabitBoard,
    private val food: FoodBoard,
    private val money: MoneyBoard,
    /** The food reader: what was said, as a meal with its numbers (from the food database where it can). */
    private val readFood: suspend (String) -> PhotoFood,
    private val today: () -> LocalDate = LocalDate::now,
    private val about: AboutStore? = null,
) {
    suspend fun prepare(action: Proposed, scope: ActionScope): Step {
        if (action.tool == "about_add") return aboutAdd(action.args)
        if (action.tool == "about_forget") return aboutForget(action.args, scope)
        val part = Helper.TOOLS.entries.firstOrNull { e -> e.value.any { it.first == action.tool } }?.key
            ?: throw Refused("The AI asked for something Kairos cannot do here (${action.tool.take(40)}).")
        if (part !in scope.parts) throw Refused("\"${part.label}\" is not ticked, so nothing of it can be changed.")
        val a = action.args
        return when (action.tool) {
            "timeline_add" -> logAdd(a)
            "timeline_edit" -> logEdit(a, scope)
            "timeline_delete" -> logDelete(a, scope)
            "todo_add" -> todoAdd(a)
            "todo_done" -> todoDone(a, scope)
            "todo_delete" -> todoDelete(a, scope)
            "note_add" -> noteAdd(a)
            "habit_check" -> habitCheck(a)
            "habit_set" -> habitSet(a)
            "habit_clear" -> habitClear(a)
            "habit_create" -> habitCreate(a)
            "food_log" -> foodLog(a)
            "food_delete" -> foodDelete(a, scope)
            "water_add" -> water(a)
            "weight_log" -> weight(a)
            "money_add" -> moneyAdd(a, scope)
            "money_edit" -> moneyEdit(a, scope)
            "money_delete" -> moneyDelete(a, scope)
            "money_category_add" -> categoryAdd(a, scope)
            else -> budgetSet(a, scope)
        }
    }

    // ---- what is remembered about you ----

    private fun store(): AboutStore = about ?: throw Refused("Nothing can be remembered here.")

    private fun aboutAdd(a: JSONObject): Step {
        val store = store()
        val text = store.check(a.text("fact"))
        return Step("Remember about you: “$text”", false) {
            val fact = store.add(text)
            val undo: Undo = { store.remove(fact.id) }
            undo
        }
    }

    private fun aboutForget(a: JSONObject, scope: ActionScope): Step {
        val store = store()
        val id = scope.refs.id(a.text("ref"), 'a')
        val fact = store.all().firstOrNull { it.id == id } ?: throw Refused("That is not in what is remembered.")
        return Step("Forget: “${fact.text}”", true) {
            store.remove(fact.id)
            val undo: Undo = { store.restore(fact) }
            undo
        }
    }

    // ---- the log, to-dos and notes ----

    private suspend fun activities(): List<Activity> = Activities.from(db.activityDao().observeAll().first())

    private suspend fun activity(name: String): Activity {
        val known = activities()
        return pick(known.filter { !it.archived }, name, "activity") { it.name }
    }

    private suspend fun logAdd(a: JSONObject): Step {
        val date = date(a)
        val activity = activity(a.text("activity"))
        val draft = LogDraft(clockText(a.text("start")), clockText(a.text("end")), activity.id, a.text("title").take(TITLE), a.text("note").take(NOTE))
        val checked = plan.check(date, draft)
        val entry = checked.entry ?: throw Refused(checked.problem.orEmpty())
        return Step("Add to your log: ${activity.name} “${entry.title}”, ${span(entry.startMinute, entry.endMinute)}, ${day(date)}" + noted(entry.note), false) {
            val id = db.entryDao().insert(entry)
            val undo: Undo = { db.entryDao().deleteById(id) }
            undo
        }
    }

    private suspend fun entry(a: JSONObject, scope: ActionScope) =
        scope.refs.id(a.text("ref"), 't')?.toLongOrNull()?.let { db.entryDao().byId(it) } ?: throw Refused("That log entry was not found.")

    private suspend fun logEdit(a: JSONObject, scope: ActionScope): Step {
        val before = entry(a, scope)
        val known = activities()
        val category = if (a.text("activity").isEmpty()) before.category else activity(a.text("activity")).id
        val draft = LogDraft(
            from = clockText(a.text("start")).ifEmpty { ClockText.format(before.startMinute) },
            to = clockText(a.text("end")).ifEmpty { before.endMinute?.let { ClockText.format(it) }.orEmpty() },
            category = category,
            title = a.text("title").take(TITLE).ifEmpty { before.title },
            note = if (a.has("note")) a.text("note").take(NOTE) else before.note,
        )
        val date = LocalDate.parse(before.date)
        val checked = plan.check(date, draft, before)
        val after = checked.entry ?: throw Refused(checked.problem.orEmpty())
        if (after == before) throw Refused("“${before.title}” is already like that.")
        fun show(e: com.lifetracker.app.data.EntryEntity) = "${Activities.byId(e.category, known).name} “${e.title}” ${span(e.startMinute, e.endMinute)}" + noted(e.note)
        return Step("Change your log, ${day(date)}: ${show(before)} → ${show(after)}", false) {
            val now = db.entryDao().byId(before.id)
            if (now != before) throw Refused("That entry has changed since. Ask again.")
            db.entryDao().update(after)
            val undo: Undo = { db.entryDao().update(before) }
            undo
        }
    }

    private suspend fun logDelete(a: JSONObject, scope: ActionScope): Step {
        val before = entry(a, scope)
        return Step("Delete from your log: “${before.title}” ${span(before.startMinute, before.endMinute)}, ${day(LocalDate.parse(before.date))}", true) {
            plan.removeEntry(before)
            val undo: Undo = { plan.restoreEntry(before) }
            undo
        }
    }

    private suspend fun todoAdd(a: JSONObject): Step {
        val date = date(a)
        val text = a.text("text").take(NOTE)
        if (text.isEmpty()) throw Refused("A to-do needs some words.")
        val time = a.text("time")
        val minutes = if (time.isEmpty()) null else ClockText.parse(time) ?: throw Refused("“$time” is not a time.")
        val at = minutes?.let { " at " + ClockText.format(it) }.orEmpty()
        return Step("Add a to-do, ${day(date)}$at: “$text”", false) {
            val todo = plan.newTodo(date, text, minutes)
            plan.restoreTodo(todo)
            val undo: Undo = { plan.removeTodo(todo) }
            undo
        }
    }

    private suspend fun todo(a: JSONObject, scope: ActionScope) =
        scope.refs.id(a.text("ref"), 'd')?.let { id -> db.planDao().allTodos().firstOrNull { it.id == id } } ?: throw Refused("That to-do was not found.")

    private suspend fun todoDone(a: JSONObject, scope: ActionScope): Step {
        val before = todo(a, scope)
        if (before.done) throw Refused("“${before.text}” is already done.")
        return Step("Tick the to-do “${before.text.take(TITLE)}”", false) {
            plan.tick(before)
            val undo: Undo = { plan.restoreTodo(before) }
            undo
        }
    }

    private suspend fun todoDelete(a: JSONObject, scope: ActionScope): Step {
        val before = todo(a, scope)
        return Step("Delete the to-do “${before.text.take(TITLE)}”", true) {
            plan.removeTodo(before)
            val undo: Undo = { plan.restoreTodo(before) }
            undo
        }
    }

    private suspend fun noteAdd(a: JSONObject): Step {
        val date = date(a)
        val text = a.text("text").take(NOTE)
        if (text.isEmpty()) throw Refused("A note needs some words.")
        return Step("Add a note, ${day(date)}: “$text”", false) {
            val note = plan.writeNote(date, text) ?: throw Refused("There was nothing to write.")
            val undo: Undo = { plan.removeNote(note) }
            undo
        }
    }

    // ---- habits ----

    private suspend fun habit(a: JSONObject): HabitEntity =
        pick(db.habitDao().allHabits().filter { it.deletedAt == 0L && !it.archived }, a.text("habit"), "habit") { it.name }

    private suspend fun record(habit: HabitEntity) = HabitRecord.of(habit, db.habitDao().completionsOf(habit.id), today())

    private fun counted(habit: HabitEntity) = habit.kind == HabitStats.KIND_COUNTED

    private fun unit(habit: HabitEntity) = habit.unitLabel.ifBlank { "times" }

    private suspend fun habitCheck(a: JSONObject): Step {
        val habit = habit(a)
        val date = pastDate(a)
        val record = record(habit)
        if (counted(habit)) {
            val add = a.number("amount") ?: habit.step
            if (add <= 0 || add > AMOUNT_MAX) throw Refused("That amount cannot be added to ${habit.name}.")
            val had = record.counts[date] ?: 0.0
            return Step("${habit.name}: add ${agentNum(add)} ${unit(habit)}, ${day(date)} (${agentNum(had)} → ${agentNum(had + add)})", false) {
                // Added to what is there when Save is pressed, not to what was there when it was asked.
                val total = (record(habit).counts[date] ?: 0.0) + add
                habitUndo(habits.setAmount(habit, date, total).change)
            }
        }
        if (FocusCredit.needsFocusSession(habit)) throw Refused("${habit.name} can only be completed with a focus session.")
        val slip = habit.kind == HabitStats.KIND_RELAPSE
        if (record.counts[date] != null && !HabitSteps.isChecklist(habit)) throw Refused("${habit.name} is already marked, ${day(date)}.")
        if (HabitSteps.isChecklist(habit) && record.rules.isCompleted(date)) throw Refused("${habit.name} is already done, ${day(date)}.")
        return Step(if (slip) "${habit.name}: mark a slip, ${day(date)}" else "Tick ${habit.name}, ${day(date)}", false) {
            val now = record(habit)
            if (if (HabitSteps.isChecklist(habit)) now.rules.isCompleted(date) else now.counts[date] != null) throw Refused("${habit.name} is already marked.")
            habitUndo(habits.tap(habit, date).change)
        }
    }

    private fun habitUndo(change: com.lifetracker.app.habits.DayChange?): Undo {
        if (change == null) throw Refused("Nothing was changed.")
        return { habits.putBack(change) }
    }

    private suspend fun habitSet(a: JSONObject): Step {
        val habit = habit(a)
        val date = pastDate(a)
        if (!counted(habit)) throw Refused("${habit.name} is not a counted habit; it can be ticked or cleared.")
        val total = a.number("total")?.takeIf { it >= 0 && it <= AMOUNT_MAX } ?: throw Refused("Say the total for ${habit.name}.")
        val had = record(habit).counts[date] ?: 0.0
        if (had == total) throw Refused("${habit.name} is already ${agentNum(total)}, ${day(date)}.")
        return Step("${habit.name}: set ${day(date)} to ${agentNum(total)} ${unit(habit)} (was ${agentNum(had)})", false) {
            habitUndo(habits.setAmount(habit, date, total).change)
        }
    }

    private suspend fun habitClear(a: JSONObject): Step {
        val habit = habit(a)
        val date = pastDate(a)
        if (db.habitDao().completion(habit.id, date.toString()) == null) throw Refused("${habit.name} has nothing recorded, ${day(date)}.")
        return Step("${habit.name}: clear what is recorded, ${day(date)}", true) {
            habitUndo(habits.clearDay(habit, date).change)
        }
    }

    private suspend fun habitCreate(a: JSONObject): Step {
        val name = a.text("name").take(TITLE)
        val kind = when (a.text("kind").lowercase(Locale.ROOT)) {
            "counted" -> HabitStats.KIND_COUNTED
            "avoid" -> HabitStats.KIND_RELAPSE
            else -> HabitStats.KIND_YES_NO
        }
        val form = HabitForm(
            name = name, kind = kind, category = a.text("category").take(TITLE),
            target = a.number("target") ?: 1.0, step = a.number("step") ?: 1.0, unitLabel = a.text("unit").take(20),
        )
        HabitEditor.validate(form)?.let { throw Refused(it) }
        if (db.habitDao().allHabits().any { it.deletedAt == 0L && it.name.equals(name, ignoreCase = true) }) throw Refused("There is already a habit called $name.")
        val what = when (kind) {
            HabitStats.KIND_COUNTED -> "counted, goal ${agentNum(form.target)} ${form.unitLabel.ifBlank { "times" }} a day, in steps of ${agentNum(form.step)}"
            HabitStats.KIND_RELAPSE -> "something to avoid"
            else -> "yes or no, every day"
        }
        return Step("New habit “$name”: $what" + if (form.category.isEmpty()) "" else ", in ${form.category}", false) {
            val had = db.habitDao().allHabits().map { it.id }.toSet()
            habits.save(form, null)?.let { throw Refused(it) }
            val made = db.habitDao().allHabits().first { it.id !in had }
            val undo: Undo = { habits.delete(made) }
            undo
        }
    }

    // ---- food, water, weight ----

    private suspend fun foodLog(a: JSONObject): Step {
        val words = a.text("text").take(NOTE)
        if (words.isEmpty()) throw Refused("Say what you ate.")
        val date = pastDate(a)
        val type = FoodLogic.MEAL_TYPES.firstOrNull { it.equals(a.text("meal_type"), ignoreCase = true) } ?: food.mealTypeNow()
        val read = readFood(words)
        val grams = read.servingGrams
        if (grams <= 0) throw Refused("The food reader gave no amount for “$words”.")
        val kind = if (read.fromDatabase) FoodSource.DATABASE else FoodSource.TEXT
        val from = when {
            read.fromDatabase -> "calories from the food database"
            read.dbShare > 0 -> "partly from the food database, the rest an AI estimate"
            else -> "an AI estimate, not from the food database"
        }
        val numbers = "${grams.roundToInt()} g · ${read.kcal.roundToInt()} kcal · protein ${read.protein.roundToInt()} g"
        return Step("Log ${read.name}: $numbers · $type, ${day(date)} · $from", false) {
            val meal = food.logRead(read, read.name, grams, type, date, kind)
            val undo: Undo = { food.delete(meal) }
            undo
        }
    }

    private suspend fun foodDelete(a: JSONObject, scope: ActionScope): Step {
        val id = scope.refs.id(a.text("ref"), 'f')
        val meal = db.foodDao().mealsBetweenOnce("0000-01-01", "9999-12-31").firstOrNull { it.id == id } ?: throw Refused("That meal was not found.")
        return Step("Delete the meal ${meal.name}, ${meal.grams.roundToInt()} g, ${day(LocalDate.parse(meal.date))}", true) {
            food.delete(meal)
            val undo: Undo = { food.restore(meal) }
            undo
        }
    }

    private suspend fun water(a: JSONObject): Step {
        val date = pastDate(a)
        val ml = a.number("ml")?.roundToInt()?.takeIf { it != 0 && it in -WATER_MAX..WATER_MAX } ?: throw Refused("Say how much water, in millilitres.")
        val had = db.foodDao().water(date.toString())?.ml ?: 0
        if (ml < 0 && had == 0) throw Refused("There is no water to take back, ${day(date)}.")
        val words = if (ml > 0) "Add $ml ml of water" else "Take back ${-ml} ml of water"
        return Step("$words, ${day(date)} ($had → ${(had + ml).coerceAtLeast(0)} ml)", false) {
            val before = db.foodDao().water(date.toString())?.ml ?: 0
            food.water(date, ml)
            val changed = (db.foodDao().water(date.toString())?.ml ?: 0) - before
            val undo: Undo = { food.water(date, -changed) }
            undo
        }
    }

    private suspend fun weight(a: JSONObject): Step {
        val date = pastDate(a)
        val kg = a.number("kg")?.takeIf { it in 20.0..400.0 } ?: throw Refused("Say the weight in kilograms.")
        val before = food.watchWeights().first().firstOrNull { it.date == date.toString() }
        return Step("Log weight ${agentNum(kg)} kg, ${day(date)}" + (before?.let { " (replaces ${agentNum(it.kg)} kg)" } ?: ""), false) {
            food.weigh(date, kg)
            val undo: Undo = { if (before == null) food.unweigh(date.toString()) else food.weigh(date, before.kg) }
            undo
        }
    }

    // ---- money ----

    private fun kindOf(a: JSONObject): Int = when (a.text("kind").lowercase(Locale.ROOT)) {
        "income" -> KIND_INCOME
        "transfer" -> KIND_TRANSFER
        else -> KIND_EXPENSE
    }

    private suspend fun categories(kind: Int) = db.moneyDao().allCategories().filter { !it.archived && it.kind == kind }

    private suspend fun account(name: String): String =
        if (name.isEmpty()) "" else pick(db.moneyDao().allAccounts().filter { !it.archived }, name, "account") { it.name }.id

    private suspend fun accountName(id: String): String = db.moneyDao().allAccounts().firstOrNull { it.id == id }?.name.orEmpty()

    private suspend fun sign(ledger: String, fallback: String): String =
        db.moneyDao().observeLedgers().first().firstOrNull { it.id == ledger }?.currency ?: fallback

    private suspend fun describe(draft: MoneyDraft, category: String, sign: String, date: LocalDate): String {
        val kind = when (draft.kind) {
            KIND_INCOME -> "income"
            KIND_TRANSFER -> "transfer"
            else -> "expense"
        }
        val amount = sign + (com.lifetracker.app.money.typedAmount(draft.amount)?.let { agentNum(it) } ?: draft.amount)
        val where = if (draft.kind == KIND_TRANSFER) {
            "from ${accountName(draft.accountId)} to ${accountName(draft.toAccountId)}"
        } else {
            "in $category" + accountName(draft.accountId).let { if (it.isEmpty()) "" else if (draft.kind == KIND_INCOME) ", into $it" else ", from $it" }
        }
        val extra = listOfNotNull(
            draft.person.takeIf { it.isNotBlank() }?.let { "person $it" },
            draft.tags.takeIf { it.isNotBlank() }?.let { "tags $it" },
        ).joinToString("") { ", $it" }
        val name = draft.name.takeIf { it.isNotBlank() }?.let { " “$it”" }.orEmpty()
        return "$kind $amount$name $where, ${day(date)}$extra" + noted(draft.note)
    }

    private suspend fun moneyAdd(a: JSONObject, scope: ActionScope): Step {
        val kind = kindOf(a)
        val date = date(a)
        val amount = a.number("amount") ?: throw Refused("Say the amount.")
        val wanted = a.text("category")
        var categoryId = ""
        var categoryName = ""
        if (kind != KIND_TRANSFER) {
            if (wanted.isEmpty()) throw Refused("Say which category.")
            val known = categories(kind)
            if (kind to wanted.lowercase(Locale.ROOT) in scope.newCategories && known.none { it.name.equals(wanted, ignoreCase = true) }) {
                categoryName = wanted
            } else {
                val found = pick(known, wanted, "category") { it.name }
                categoryId = found.id
                categoryName = found.name
            }
        }
        val draft = MoneyDraft(
            kind = kind, amount = plain(amount), name = a.text("name").take(TITLE), categoryId = categoryId, date = date.toString(),
            accountId = account(a.text("account")), toAccountId = if (kind == KIND_TRANSFER) account(a.text("to_account")) else "",
            person = a.text("person").take(TITLE), tags = a.list("tags").joinToString(","), note = a.text("note").take(NOTE),
        )

        // Built again when saved, so a category made a moment earlier is found.
        suspend fun build(): com.lifetracker.app.data.MoneyEntryEntity {
            var now = draft
            var known = categories(kind)
            if (kind != KIND_TRANSFER && now.categoryId.isEmpty()) {
                val made = known.firstOrNull { it.name.equals(categoryName, ignoreCase = true) } ?: throw Refused("Save the new category “$categoryName” first.")
                now = now.copy(categoryId = made.id)
            }
            val built = now.build(null, known)
            return built.entry?.copy(ledgerId = scope.ledger) ?: throw Refused(built.problem.orEmpty())
        }
        if (draft.categoryId.isNotEmpty() || kind == KIND_TRANSFER) build()
        else if (com.lifetracker.app.money.typedAmount(draft.amount) == null) throw Refused("The amount has to be above zero.")

        return Step("Money: add " + describe(draft, categoryName, sign(scope.ledger, scope.currency), date), false) {
            val entry = build()
            money.save(entry)
            val undo: Undo = { money.delete(entry) }
            undo
        }
    }

    private suspend fun moneyEntry(a: JSONObject, scope: ActionScope) =
        scope.refs.id(a.text("ref"), 'm')?.let { id -> db.moneyDao().allEntries().firstOrNull { it.id == id } }
            ?: throw Refused("That money entry was not found.")

    private suspend fun moneyEdit(a: JSONObject, scope: ActionScope): Step {
        val before = moneyEntry(a, scope)
        val known = db.moneyDao().allCategories().filter { it.kind == before.kind }
        var draft = MoneyDraft.of(before)
        a.number("amount")?.let { draft = draft.copy(amount = plain(it)) }
        if (a.text("name").isNotEmpty()) draft = draft.copy(name = a.text("name").take(TITLE))
        if (a.text("category").isNotEmpty() && before.kind != KIND_TRANSFER) {
            draft = draft.copy(categoryId = pick(known.filter { !it.archived }, a.text("category"), "category") { it.name }.id)
        }
        if (a.text("date").isNotEmpty()) draft = draft.copy(date = date(a).toString())
        if (a.text("account").isNotEmpty()) draft = draft.copy(accountId = account(a.text("account")))
        if (a.text("to_account").isNotEmpty()) draft = draft.copy(toAccountId = account(a.text("to_account")))
        if (a.has("person")) draft = draft.copy(person = a.text("person").take(TITLE))
        if (a.has("tags")) draft = draft.copy(tags = a.list("tags").joinToString(","))
        if (a.has("note")) draft = draft.copy(note = a.text("note").take(NOTE))
        val built = draft.build(before, known)
        val after = built.entry ?: throw Refused(built.problem.orEmpty())
        if (after == before) throw Refused("“${before.name}” is already like that.")
        val sign = sign(before.ledgerId, scope.currency)
        suspend fun show(e: com.lifetracker.app.data.MoneyEntryEntity) =
            describe(MoneyDraft.of(e), known.firstOrNull { it.id == e.categoryId }?.name.orEmpty(), sign, LocalDate.parse(e.date))
        return Step("Money: change ${show(before)} → ${show(after)}", false) {
            if (db.moneyDao().allEntries().none { it == before }) throw Refused("That entry has changed since. Ask again.")
            money.save(after)
            val undo: Undo = { money.save(before) }
            undo
        }
    }

    private suspend fun moneyDelete(a: JSONObject, scope: ActionScope): Step {
        val before = moneyEntry(a, scope)
        val category = db.moneyDao().allCategories().firstOrNull { it.id == before.categoryId }?.name.orEmpty()
        val words = describe(MoneyDraft.of(before), category, sign(before.ledgerId, scope.currency), LocalDate.parse(before.date))
        return Step("Money: delete $words", true) {
            money.delete(before)
            val undo: Undo = { money.save(before) }
            undo
        }
    }

    private suspend fun categoryAdd(a: JSONObject, scope: ActionScope): Step {
        val name = a.text("name").take(TITLE)
        if (name.isEmpty()) throw Refused("A category needs a name.")
        val kind = if (kindOf(a) == KIND_INCOME) KIND_INCOME else KIND_EXPENSE
        if (db.moneyDao().allCategories().any { it.kind == kind && it.name.equals(name, ignoreCase = true) }) {
            throw Refused("There is already a category called $name.")
        }
        scope.newCategories.add(kind to name.lowercase(Locale.ROOT))
        val label = if (kind == KIND_INCOME) "income" else "spending"
        return Step("Money: new $label category “$name”", false) {
            val category = MoneyCategoryEntity(MoneyStats.newId(), name, HabitEditor.PALETTE.first(), kind, -1, false, "tag")
            money.saveCategory(category)
            val undo: Undo = { money.removeCategory(category) }
            undo
        }
    }

    private suspend fun budgetSet(a: JSONObject, scope: ActionScope): Step {
        val amount = a.number("amount")?.takeIf { it > 0 && it < 1e12 } ?: throw Refused("Say the budget amount.")
        val wanted = a.text("category")
        val category = if (wanted.isEmpty()) null else pick(categories(KIND_EXPENSE).filter { it.parentId.isEmpty() }, wanted, "category") { it.name }
        val id = category?.id.orEmpty()
        suspend fun current() = db.moneyDao().allBudgets().firstOrNull { it.categoryId == id && it.ledgerId == scope.ledger }
        val sign = sign(scope.ledger, scope.currency)
        val had = current()?.let { " (was $sign${agentNum(it.amount)})" }.orEmpty()
        val what = category?.let { "the ${it.name} budget" } ?: "the monthly budget"
        return Step("Money: set $what to $sign${agentNum(amount)}$had", false) {
            val before = current()
            money.saveBudget(scope.ledger, id, amount)
            val undo: Undo = {
                // Removing only this row: taking a total budget away the usual way would take the category budgets with it.
                if (before == null) current()?.let { db.moneyDao().deleteBudget(it.id) } else money.saveBudget(scope.ledger, id, before.amount)
            }
            undo
        }
    }

    // ---- small things ----

    /** The one item [wanted] names: the same name, or else the only one containing it. Never a guess between several. */
    private fun <T> pick(items: List<T>, wanted: String, what: String, name: (T) -> String): T {
        val w = fold(wanted)
        if (w.isEmpty()) throw Refused("Which $what? None was named.")
        items.firstOrNull { fold(name(it)) == w }?.let { return it }
        val near = items.filter { fold(name(it)).contains(w) }
        if (near.size == 1) return near.single()
        if (near.size > 1) throw Refused("Which $what: ${near.joinToString(" or ") { name(it) }}?")
        throw Refused("There is no $what called “${wanted.take(TITLE)}”.")
    }

    private fun fold(text: String) = text.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

    private fun date(a: JSONObject): LocalDate {
        val text = a.text("date")
        if (text.isEmpty()) return today()
        return runCatching { LocalDate.parse(text) }.getOrNull()?.takeIf { it.year in 2000..2100 } ?: throw Refused("“${text.take(20)}” is not a date.")
    }

    private fun pastDate(a: JSONObject): LocalDate = date(a).also { if (it.isAfter(today())) throw Refused("That day has not come yet.") }

    private fun day(date: LocalDate): String = DayModel.title(date, today()).let { if (date.year == today().year) it else "$it ${date.year}" }

    /** "9:5" and the like become "09:05"; what is not a time is left for the check to complain about. */
    private fun clockText(text: String): String = if (text.isEmpty()) "" else ClockText.parse(text)?.let { ClockText.format(it) } ?: text

    private fun span(from: Int, to: Int?): String = ClockText.format(from) + (to?.let { "–" + ClockText.format(it) } ?: "")

    private fun noted(note: String): String = if (note.isBlank()) "" else " (note: $note)"

    private fun plain(value: Double): String = java.math.BigDecimal.valueOf(value).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    private companion object {
        const val TITLE = 120
        const val NOTE = 500
        const val WATER_MAX = 5_000
        const val AMOUNT_MAX = 1_000_000.0
    }
}

/** A change the AI asked for, after checking: a [step] to offer, or why it is not offered. */
class Checked(val step: Step?, val refusal: String? = null)

/** Checks every change of one answer, in order. One that fails does not stop the others. */
suspend fun PcActions.prepareAll(actions: List<Proposed>, scope: ActionScope): List<Checked> = actions.map { action ->
    try {
        Checked(prepare(action, scope))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Checked(null, e.message ?: "That change could not be checked.")
    }
}
