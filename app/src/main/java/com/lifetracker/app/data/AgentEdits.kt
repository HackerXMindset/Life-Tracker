package com.lifetracker.app.data

import android.content.Context
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale
import org.json.JSONObject

/**
 * The edits the assistant could not do before: habits (edit, archive, notes), meals, food and water goals, weight, supplements, Timeline
 * activities, moving an entry to another money book, and category colours and account order. Each is checked ([validate]) before a card is
 * shown and done by [run]; the rest of the app sees them like anything tapped.
 */
object AgentEdits {
    val TOOLS = setOf(
        "habit_edit", "habit_archive", "habit_note_add", "food_edit", "food_goal_set", "water_goal_set", "weight_log", "weight_delete",
        "supplement_taken", "activity_edit", "activity_archive", "money_entry_move", "money_category_style", "money_account_reorder",
    )

    private fun fold(s: String) = TrackerMigration.fold(s)

    private fun dateOf(a: JSONObject): LocalDate {
        val raw = a.text("date")
        if (raw.isEmpty()) return LocalDate.now()
        return runCatching { LocalDate.parse(raw) }.getOrNull() ?: throw AgentException("\"$raw\" is not a date I can read.")
    }

    private suspend fun habitIn(dao: HabitDao, name: String, archived: Boolean): HabitEntity {
        val pool = dao.allHabits().filter { it.deletedAt == 0L && it.archived == archived }
        return AgentRules.match(pool, name) { it.name } ?: throw AgentException("There is no ${if (archived) "archived " else ""}habit called \"$name\".")
    }

    /** "#E0463A" or a plain colour word as 0xFFRRGGBB, or null. */
    fun colorOf(text: String): Long? {
        val t = text.trim().lowercase(Locale.ROOT).removePrefix("#")
        val named = mapOf(
            "red" to 0xFFE0463AL, "green" to 0xFF17785AL, "blue" to 0xFF2E86DEL, "orange" to 0xFFE8812EL, "purple" to 0xFF8E5BD9L,
            "pink" to 0xFFE0577AL, "teal" to 0xFF3AAFA9L, "yellow" to 0xFFE5B22BL, "brown" to 0xFF8D6E63L, "grey" to 0xFF738078L, "gray" to 0xFF738078L,
        )
        named[t]?.let { return it }
        if (t.length == 6 && t.all { it in "0123456789abcdef" }) return 0xFF000000L or t.toLong(16)
        return null
    }

    // ---- checking ----

    suspend fun validate(context: Context, tool: String, a: JSONObject): String? {
        val db = AppDatabase.get(context)
        return try {
            when (tool) {
                "habit_edit" -> {
                    val h = habitIn(db.habitDao(), a.text("habit"), false)
                    if ((a.has("target") || a.has("unit") || a.has("step")) && h.kind != HabitStats.KIND_COUNTED) throw AgentException("${h.name} is not a counted habit, so it has no goal, unit or step.")
                    null
                }
                "habit_archive" -> { habitIn(db.habitDao(), a.text("habit"), a.flag("archived") == false); null }
                "habit_note_add" -> {
                    habitIn(db.habitDao(), a.text("habit"), false)
                    if (a.text("text").isEmpty()) throw AgentException("The note is empty.")
                    null
                }
                "food_edit" -> { mealByRef(db.foodDao(), a); null }
                "food_goal_set" -> goalFrom(db.foodDao().allGoals(), a).let { null }
                "water_goal_set" -> {
                    if ((a.number("goal_ml") ?: a.number("glass_ml")) == null) throw AgentException("I need the water goal or the glass size in ml.")
                    null
                }
                "weight_log" -> {
                    val kg = a.number("kg") ?: throw AgentException("I need the weight in kg.")
                    if (kg !in 20.0..400.0) throw AgentException("$kg kg does not look like a body weight.")
                    if (dateOf(a).isAfter(LocalDate.now())) throw AgentException("That day has not come yet.")
                    null
                }
                "weight_delete" -> {
                    val d = dateOf(a).toString()
                    if (db.foodExtrasDao().allWeights().none { it.date == d }) throw AgentException("There is no weigh-in on $d.")
                    null
                }
                "supplement_taken" -> { supplementFor(db.foodExtrasDao(), a.text("supplement")); null }
                "activity_edit" -> {
                    activityFor(db.activityDao(), a.text("activity"), false)
                    val n = a.text("name")
                    if (n.isNotEmpty() && db.activityDao().all().any { !it.archived && fold(it.name) == fold(n) && fold(it.name) != fold(a.text("activity")) }) throw AgentException("There is already an activity called \"$n\".")
                    null
                }
                "activity_archive" -> { activityFor(db.activityDao(), a.text("activity"), a.flag("archived") == false); null }
                "money_entry_move" -> {
                    entryByRef(db.moneyDao(), a)
                    bookFor(context, db.moneyDao(), a.text("ledger"))
                    null
                }
                "money_category_style" -> {
                    categoryFor(db.moneyDao(), a)
                    if (a.text("color").isNotEmpty() && colorOf(a.text("color")) == null) throw AgentException("\"${a.text("color")}\" is not a colour I know (use red, blue, green... or #RRGGBB).")
                    if (a.text("color").isEmpty() && !a.has("icon")) throw AgentException("It did not say a colour or an icon.")
                    null
                }
                "money_account_reorder" -> {
                    val order = a.list("order")
                    if (order.isEmpty()) throw AgentException("It did not list the accounts in order.")
                    val all = db.moneyDao().allAccounts().filter { !it.archived }
                    order.forEach { n -> AgentRules.match(all, n) { it.name } ?: throw AgentException("There is no account called \"$n\".") }
                    null
                }
                else -> null
            }
        } catch (e: AgentException) {
            e.message
        }
    }

    // ---- looking things up ----

    private suspend fun mealByRef(dao: FoodDao, a: JSONObject): MealEntity {
        val ref = a.text("ref")
        if (ref.isEmpty()) throw AgentException("It did not say which meal.")
        return AgentRules.byRef(dao.allMeals(), ref) { it.id } ?: throw AgentException("I could not find the meal #$ref.")
    }

    private suspend fun supplementFor(dao: FoodExtrasDao, name: String): SupplementEntity =
        AgentRules.match(dao.allSupplements(), name) { it.name } ?: throw AgentException("There is no supplement called \"$name\".")

    private suspend fun activityFor(dao: ActivityTypeDao, name: String, archived: Boolean): ActivityTypeEntity {
        val pool = dao.all().filter { it.archived == archived }
        return AgentRules.match(pool, name) { it.name } ?: AgentRules.match(pool, name) { it.id }
            ?: throw AgentException("There is no ${if (archived) "archived " else ""}activity called \"$name\".")
    }

    private suspend fun entryByRef(dao: MoneyDao, a: JSONObject): MoneyEntryEntity {
        val ref = a.text("ref")
        if (ref.isEmpty()) throw AgentException("It did not say which entry.")
        return AgentRules.byRef(dao.allEntries(), ref) { it.id } ?: throw AgentException("I could not find the entry #$ref.")
    }

    /** The money book named (null is the main book); a missing one throws. */
    private suspend fun bookFor(context: Context, dao: MoneyDao, name: String): MoneyLedgerEntity? {
        val w = fold(name)
        if (w.isEmpty()) throw AgentException("Which money book? I need its name.")
        if (w == "main" || w == fold(MoneySettings(context).mainLedgerName)) return null
        return AgentRules.match(dao.allLedgers(), name) { it.name } ?: throw AgentException("There is no money book called \"$name\".")
    }

    private suspend fun categoryFor(dao: MoneyDao, a: JSONObject): MoneyCategoryEntity {
        val kind = if (a.text("kind").lowercase(Locale.ROOT) == "income") KIND_INCOME else KIND_EXPENSE
        val name = a.text("category")
        return AgentRules.match(dao.allCategories().filter { !it.archived && it.kind == kind }, name) { it.name }
            ?: throw AgentException("There is no ${if (kind == KIND_INCOME) "income" else "expense"} category called \"$name\".")
    }

    /** The goal to save from what was said: unnamed numbers keep the current goal's. */
    fun goalFrom(goals: List<FoodGoalEntity>, a: JSONObject, today: LocalDate = LocalDate.now()): FoodGoalEntity {
        val base = goals.filter { it.date <= today.toString() }.maxByOrNull { it.date }
        val kcal = a.number("kcal") ?: base?.kcal ?: throw AgentException("I need the calorie goal.")
        val protein = a.number("protein") ?: base?.protein ?: 0.0
        val carbs = a.number("carbs") ?: base?.carbs ?: 0.0
        val fat = a.number("fat") ?: base?.fat ?: 0.0
        if (kcal < 500 || kcal > 10_000) throw AgentException("${agentNum(kcal)} kcal a day does not look right.")
        if (protein < 0 || carbs < 0 || fat < 0) throw AgentException("Goals cannot be negative.")
        return FoodGoalEntity(today.toString(), kcal, carbs, fat, protein)
    }

    // ---- the card, written from the real thing ----

    /** A card line built from what the app found, so it never rests on the assistant's own words. Returns the action as it was when it cannot. */
    suspend fun checkedCard(context: Context, action: AgentAction): AgentAction {
        val db = AppDatabase.get(context)
        val a = action.args
        return try {
            when (action.tool) {
                "food_edit" -> {
                    val m = mealByRef(db.foodDao(), a)
                    val ch = ArrayList<String>()
                    a.number("grams")?.let { ch += "amount ${agentNum(m.grams)} g → ${agentNum(it)} g (${Math.round(m.kcal100 * it / 100)} kcal)" }
                    if (a.text("meal_type").isNotEmpty()) ch += "${m.mealType} → ${a.text("meal_type")}"
                    if (a.text("time").isNotEmpty()) ch += "time ${AgentFood.clock(m.minuteOfDay)} → ${a.text("time")}"
                    if (a.text("date").isNotEmpty()) ch += "date → ${EntryFilter.shortDate(a.text("date"))}"
                    if (a.text("name").isNotEmpty()) ch += "name → ${a.text("name")}"
                    if (ch.isEmpty()) action else action.copy(summary = "Change ${m.name} (${EntryFilter.shortDate(m.date)}): ${ch.joinToString(", ")}")
                }
                "habit_edit" -> {
                    val h = habitIn(db.habitDao(), a.text("habit"), false)
                    val ch = ArrayList<String>()
                    if (a.text("name").isNotEmpty()) ch += "name → ${a.text("name")}"
                    a.number("target")?.let { ch += "goal ${agentNum(h.target)} → ${agentNum(it)}" }
                    a.number("step")?.let { ch += "step ${agentNum(h.step)} → ${agentNum(it)}" }
                    if (a.text("unit").isNotEmpty()) ch += "unit → ${a.text("unit")}"
                    if (a.text("icon").isNotEmpty()) ch += "icon → ${a.text("icon")}"
                    if (a.has("category")) ch += "category → ${a.text("category").ifEmpty { "none" }}"
                    if (a.has("description")) ch += "description changed"
                    if (ch.isEmpty()) action else action.copy(summary = "Change habit ${h.name}: ${ch.joinToString(", ")}")
                }
                "food_goal_set" -> {
                    val g = goalFrom(db.foodDao().allGoals(), a)
                    action.copy(summary = "Daily food goal from today: ${Math.round(g.kcal)} kcal, protein ${Math.round(g.protein)} g, carbs ${Math.round(g.carbs)} g, fat ${Math.round(g.fat)} g")
                }
                "weight_log" -> {
                    val d = dateOf(a).toString()
                    val old = db.foodExtrasDao().allWeights().firstOrNull { it.date == d }
                    action.copy(summary = "Log weight ${agentNum(a.number("kg") ?: 0.0)} kg on ${EntryFilter.shortDate(d)}" + (old?.let { " (replaces ${agentNum(it.kg)} kg)" } ?: ""))
                }
                "weight_delete" -> {
                    val d = dateOf(a).toString()
                    val old = db.foodExtrasDao().allWeights().firstOrNull { it.date == d } ?: throw AgentException("There is no weigh-in on $d.")
                    action.copy(summary = "Delete the weigh-in of ${EntryFilter.shortDate(d)} (${agentNum(old.kg)} kg)")
                }
                "money_entry_move" -> {
                    val e = entryByRef(db.moneyDao(), a)
                    val book = bookFor(context, db.moneyDao(), a.text("ledger"))
                    action.copy(summary = "Move ${e.name} ${agentNum(e.amount)} (${EntryFilter.shortDate(e.date)}) to the ${book?.name ?: MoneySettings(context).mainLedgerName} book")
                }
                else -> action
            }
        } catch (e: AgentException) {
            action
        }
    }

    // ---- doing ----

    /** What [AgentUndo] must capture before [tool] runs (weights, which no diff covers). */
    suspend fun captureBefore(context: Context, tool: String, a: JSONObject, u: AgentUndo.Builder) {
        if (tool == "weight_log" || tool == "weight_delete") {
            val d = runCatching { dateOf(a).toString() }.getOrNull() ?: return
            u.weight(d, AppDatabase.get(context).foodExtrasDao().allWeights().firstOrNull { it.date == d })
        }
    }

    suspend fun run(context: Context, tool: String, a: JSONObject): String {
        val db = AppDatabase.get(context)
        return when (tool) {
            "habit_edit" -> {
                val dao = db.habitDao()
                val h = habitIn(dao, a.text("habit"), false)
                var form = HabitEditor.formFrom(h)
                if (a.text("name").isNotEmpty()) {
                    if (dao.allHabits().any { it.deletedAt == 0L && it.id != h.id && fold(it.name) == fold(a.text("name")) }) throw AgentException("There is already a habit called \"${a.text("name")}\".")
                    form = form.copy(name = a.text("name"))
                }
                if (a.has("icon")) form = form.copy(icon = a.text("icon"))
                if (a.has("category")) form = form.copy(category = a.text("category"))
                if (a.has("description")) form = form.copy(description = a.text("description"))
                if (h.kind == HabitStats.KIND_COUNTED) {
                    a.number("target")?.let { form = form.copy(target = it) }
                    a.number("step")?.let { form = form.copy(step = it) }
                    if (a.has("unit")) form = form.copy(unitLabel = a.text("unit"))
                }
                HabitEditor.validate(form)?.let { throw AgentException(it) }
                val next = HabitEditor.build(form, h, h.id, h.sortOrder, LocalDate.now(), LocalDateTime.now())
                if (next.category.isNotEmpty() && dao.allCategories().none { it.name == next.category }) {
                    val known = dao.allCategories()
                    dao.upsertCategories(listOf(CategoryEntity(HabitEditor.newId(), next.category, next.color, (known.maxOfOrNull { it.sortOrder } ?: -1) + 1)))
                }
                dao.upsertHabit(next)
                HabitSyncState(context).stamp(h.id)
                "Changed the habit ${next.name}"
            }
            "habit_archive" -> {
                val dao = db.habitDao()
                val hide = a.flag("archived") != false
                val h = habitIn(dao, a.text("habit"), !hide)
                dao.upsertHabit(h.copy(archived = hide))
                HabitSyncState(context).stamp(h.id)
                if (hide) "Archived the habit ${h.name} (Habits → archived brings it back)" else "Brought back the habit ${h.name}"
            }
            "habit_note_add" -> {
                val h = habitIn(db.habitDao(), a.text("habit"), false)
                val date = dateOf(a)
                val note = HabitNotes.create(HabitEditor.newId(), h.id, date, a.text("text"), LocalDateTime.now()) ?: throw AgentException("The note is empty.")
                db.planDao().upsertNote(note)
                HabitSyncState(context).stamp(note.id)
                "Added a note to ${h.name}"
            }
            "food_edit" -> {
                val dao = db.foodDao()
                val m = mealByRef(dao, a)
                var e = m
                a.number("grams")?.let { if (it <= 0) throw AgentException("The amount must be above zero.") else e = e.copy(grams = it) }
                if (a.text("name").isNotEmpty()) e = e.copy(name = a.text("name"))
                if (a.text("date").isNotEmpty()) e = e.copy(date = dateOf(a).toString())
                if (a.text("time").isNotEmpty()) e = e.copy(minuteOfDay = AgentFood.minuteOf(a.text("time")) ?: throw AgentException("\"${a.text("time")}\" is not a time I can read (use 24-hour, like 13:30)."))
                if (a.text("meal_type").isNotEmpty()) {
                    val t = a.text("meal_type").lowercase(Locale.ROOT)
                    if (t !in FoodLogic.MEAL_TYPES) throw AgentException("A meal type is breakfast, lunch, dinner or snack.")
                    e = e.copy(mealType = t)
                }
                if (e == m) throw AgentException("Nothing to change on that meal.")
                dao.upsertMeal(e)
                "Changed ${e.name}: ${agentNum(e.grams)} g, ${Math.round(e.kcal)} kcal (${e.mealType}, ${e.date})"
            }
            "food_goal_set" -> {
                val g = goalFrom(db.foodDao().allGoals(), a)
                db.foodDao().upsertGoals(listOf(g))
                "Daily food goal: ${Math.round(g.kcal)} kcal, protein ${Math.round(g.protein)} g, carbs ${Math.round(g.carbs)} g, fat ${Math.round(g.fat)} g"
            }
            "water_goal_set" -> {
                val goal = a.number("goal_ml")?.toInt() ?: FoodSettings.waterGoalMl(context)
                val glass = a.number("glass_ml")?.toInt() ?: FoodSettings.glassMl(context)
                FoodSettings.setWater(context, goal, glass)
                "Water goal ${FoodSettings.waterGoalMl(context)} ml, one glass ${FoodSettings.glassMl(context)} ml"
            }
            "weight_log" -> {
                val kg = a.number("kg") ?: throw AgentException("I need the weight in kg.")
                val d = dateOf(a).toString()
                db.foodExtrasDao().setWeight(WeightEntity(d, kg))
                "Weight ${agentNum(kg)} kg on $d"
            }
            "weight_delete" -> {
                val d = dateOf(a).toString()
                val old = db.foodExtrasDao().allWeights().firstOrNull { it.date == d } ?: throw AgentException("There is no weigh-in on $d.")
                db.foodExtrasDao().deleteWeight(d)
                "Deleted the weigh-in of $d (${agentNum(old.kg)} kg)"
            }
            "supplement_taken" -> {
                val s = supplementFor(db.foodExtrasDao(), a.text("supplement"))
                val d = dateOf(a)
                if (d.isAfter(LocalDate.now())) throw AgentException("That day has not come yet.")
                val minute = AgentFood.minuteOf(a.text("time")) ?: LocalDateTime.now().let { it.hour * 60 + it.minute }
                db.foodExtrasDao().setTaken(SupplementTakenEntity(s.id, d.toString(), minute))
                "Marked ${s.name} as taken on $d"
            }
            "activity_edit" -> {
                val dao = db.activityDao()
                val t = activityFor(dao, a.text("activity"), false)
                var e = t
                if (a.text("name").isNotEmpty()) e = e.copy(name = a.text("name"))
                a.number("goal_minutes")?.let { e = e.copy(goalMinutes = it.toInt().coerceAtLeast(0)) }
                if (a.text("goal").isNotEmpty()) e = e.copy(goalKind = if (a.text("goal") == "at_most") ActivityTypeEntity.GOAL_AT_MOST else ActivityTypeEntity.GOAL_AT_LEAST)
                if (a.has("icon")) e = e.copy(icon = a.text("icon"))
                colorOf(a.text("color"))?.let { e = e.copy(color = it) }
                if (e == t) throw AgentException("Nothing to change on ${t.name}.")
                dao.upsert(e)
                "Changed the activity ${e.name}" + if (e.goalMinutes > 0) " (goal ${e.goalMinutes} min a day)" else ""
            }
            "activity_archive" -> {
                val dao = db.activityDao()
                val hide = a.flag("archived") != false
                val t = activityFor(dao, a.text("activity"), !hide)
                dao.upsert(t.copy(archived = hide))
                if (hide) "Archived the activity ${t.name} (its Timeline entries stay)" else "Brought back the activity ${t.name}"
            }
            "money_entry_move" -> {
                val dao = db.moneyDao()
                val e = entryByRef(dao, a)
                val book = bookFor(context, dao, a.text("ledger"))
                val id = book?.id.orEmpty()
                if (e.ledgerId == id) throw AgentException("It is already in that book.")
                dao.upsertEntry(e.copy(ledgerId = id))
                "Moved ${e.name} ${agentNum(e.amount)} to the ${book?.name ?: MoneySettings(context).mainLedgerName} book"
            }
            "money_category_style" -> {
                val dao = db.moneyDao()
                val c = categoryFor(dao, a)
                var e = c
                colorOf(a.text("color"))?.let { e = e.copy(color = it) }
                if (a.has("icon")) e = e.copy(icon = a.text("icon"))
                if (e == c) throw AgentException("Nothing to change on ${c.name}.")
                dao.upsertCategory(e)
                // Sub-categories follow the colour of their main category, as when they are made.
                if (c.parentId.isEmpty() && e.color != c.color) dao.allCategories().filter { it.parentId == c.id }.forEach { dao.upsertCategory(it.copy(color = e.color)) }
                "Styled the category ${c.name}"
            }
            "money_account_reorder" -> {
                val dao = db.moneyDao()
                val all = dao.allAccounts()
                val live = all.filter { !it.archived }
                val first = a.list("order").mapNotNull { n -> AgentRules.match(live, n) { it.name } }.distinctBy { it.id }
                val rest = live.filter { r -> first.none { it.id == r.id } }.sortedBy { it.sortOrder }
                (first + rest).forEachIndexed { i, acc -> if (acc.sortOrder != i) dao.upsertAccount(acc.copy(sortOrder = i)) }
                "Accounts reordered: " + (first + rest).joinToString(", ") { it.name }
            }
            else -> throw AgentException("I cannot do \"$tool\" yet.")
        }
    }
}
