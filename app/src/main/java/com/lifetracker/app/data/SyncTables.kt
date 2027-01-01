package com.lifetracker.app.data

import org.json.JSONObject

/**
 * One kind of row that the phone and the PC both hold, as a backup file and the folder sync write it. [keys] are the
 * fields that tell one row from another; a table with none (the Timeline, whose numbers differ between devices) is told
 * apart by what a row says.
 */
class SyncTable<E>(
    val name: String,
    val sql: String,
    val keys: List<String>,
    val toJson: (E) -> JSONObject,
    val fromJson: (JSONObject) -> E,
    val all: suspend (AppDatabase) -> List<E>,
    val put: suspend (AppDatabase, List<E>) -> Unit,
    /** When a row is on both sides of a backup and there is nothing to compare with, the bigger of this field is kept. */
    val bigger: String? = null,
) {
    /** The row as this app would write it, so two copies of one row compare equal. */
    fun clean(o: JSONObject): JSONObject = toJson(fromJson(o))

    suspend fun read(db: AppDatabase): List<JSONObject> = all(db).map(toJson)

    suspend fun write(db: AppDatabase, rows: List<JSONObject>) = put(db, rows.map(fromJson))

    /** What tells this row from the others, for a table that has [keys]. */
    fun keyOf(row: JSONObject): String = keys.joinToString("\u0001") { row.get(it).toString() }
}

object SyncTables {
    /** These go through the Streak files already, which have their own rules for deleting. */
    val inStreakFiles = setOf("habits", "completions", "categories", "notes")

    /** The PC cannot change or delete these, so a row missing there says nothing: it was never received. */
    val phoneOnlyEdits = setOf("activityTypes")

    val all: List<SyncTable<*>> = listOf(
        SyncTable("entries", "entries", emptyList(), BackupRows::entryJson, BackupRows::entry, { it.entryDao().all() },
            // The number is this database's own, so a new one is given.
            { db, rows -> db.entryDao().insertAll(rows.map { it.copy(id = 0) }) }),
        SyncTable("habits", "habits", listOf("id"), BackupRows::habitJson, BackupRows::habit, { it.habitDao().allHabits() }, { db, r -> db.habitDao().upsertHabits(r) }),
        SyncTable("completions", "habit_completions", listOf("habitId", "date"), BackupRows::completionJson, BackupRows::completion,
            { it.habitDao().allCompletions() }, { db, r -> db.habitDao().upsertCompletions(r) }, bigger = "count"),
        SyncTable("categories", "categories", listOf("id"), BackupRows::categoryJson, BackupRows::category, { it.habitDao().allCategories() }, { db, r -> db.habitDao().upsertCategories(r) }),
        SyncTable("todoTags", "todo_tags", listOf("id"), BackupRows::todoTagJson, BackupRows::todoTag, { it.planDao().allTodoTags() }, { db, r -> db.planDao().upsertTodoTags(r) }),
        SyncTable("todos", "todos", listOf("id"), BackupRows::todoJson, BackupRows::todo, { it.planDao().allTodos() }, { db, r -> db.planDao().upsertTodos(r) }),
        SyncTable("notes", "notes", listOf("id"), BackupRows::noteJson, BackupRows::note, { it.planDao().allNotes() }, { db, r -> db.planDao().upsertNotes(r) }),
        SyncTable("meals", "meals", listOf("id"), BackupRows::mealJson, BackupRows::meal, { it.foodDao().allMeals() }, { db, r -> db.foodDao().upsertMeals(r) }),
        SyncTable("foodGoals", "food_goals", listOf("date"), BackupRows::goalJson, BackupRows::goal, { it.foodDao().allGoals() }, { db, r -> db.foodDao().upsertGoals(r) }),
        SyncTable("water", "water_log", listOf("date"), BackupRows::waterJson, BackupRows::waterRow, { it.foodDao().allWater() }, { db, r -> db.foodDao().upsertWater(r) }, bigger = "ml"),
        SyncTable("foods", "foods", listOf("id"), BackupRows::foodJson, BackupRows::food, { it.foodDao().allFoods() }, { db, r -> db.foodDao().upsertFoods(r) }),
        SyncTable("foodFavourites", "food_favourites", listOf("foodId"), BackupRows::foodFavouriteJson, BackupRows::foodFavourite, { it.foodDao().allFavourites() }, { db, r -> db.foodDao().upsertFavourites(r) }),
        SyncTable("savedMeals", "saved_meals", listOf("id"), BackupRows::savedMealJson, BackupRows::savedMeal, { it.foodDao().allSavedMeals() }, { db, r -> db.foodDao().upsertSavedMeals(r) }),
        SyncTable("nutrients", "nutrients", listOf("id"), BackupRows::nutrientJson, BackupRows::nutrient, { it.foodDao().allNutrients() }, { db, r -> db.foodDao().upsertNutrients(r) }),
        SyncTable("foodNutrients", "food_nutrients", listOf("foodRef", "nutrientId"), BackupRows::foodNutrientJson, BackupRows::foodNutrient,
            { it.foodDao().allFoodNutrients() }, { db, r -> db.foodDao().upsertFoodNutrients(r) }),
        SyncTable("supplements", "supplements", listOf("id"), BackupRows::supplementJson, BackupRows::supplement, { it.foodExtrasDao().allSupplements() }, { db, r -> db.foodExtrasDao().upsertSupplements(r) }),
        SyncTable("supplementTaken", "supplement_taken", listOf("supplementId", "date"), BackupRows::takenJson, BackupRows::taken, { it.foodExtrasDao().allTaken() }, { db, r -> db.foodExtrasDao().upsertTaken(r) }),
        SyncTable("weights", "weights", listOf("date"), BackupRows::weightJson, BackupRows::weight, { it.foodExtrasDao().allWeights() }, { db, r -> db.foodExtrasDao().upsertWeights(r) }),
        SyncTable("fasts", "fasts", listOf("id"), BackupRows::fastJson, BackupRows::fast, { it.foodExtrasDao().allFasts() }, { db, r -> db.foodExtrasDao().upsertFasts(r) }),
        SyncTable("batches", "batches", listOf("id"), BackupRows::batchJson, BackupRows::batch, { it.foodExtrasDao().allBatches() }, { db, r -> db.foodExtrasDao().upsertBatches(r) }),
        SyncTable("mealPlans", "meal_plans", listOf("id"), BackupRows::planJson, BackupRows::plan, { it.foodExtrasDao().allPlans() }, { db, r -> db.foodExtrasDao().upsertPlans(r) }),
        SyncTable("foodTrackers", "food_trackers", listOf("id"), BackupRows::trackerJson, BackupRows::tracker, { it.foodExtrasDao().allTrackers() }, { db, r -> db.foodExtrasDao().upsertTrackers(r) }),
        SyncTable("trackerEvents", "tracker_events", listOf("id"), BackupRows::trackerEventJson, BackupRows::trackerEvent, { it.foodExtrasDao().allEvents() }, { db, r -> db.foodExtrasDao().upsertEvents(r) }),
        SyncTable("moneyCategories", "money_categories", listOf("id"), BackupRows::moneyCategoryJson, BackupRows::moneyCategory, { it.moneyDao().allCategories() }, { db, r -> db.moneyDao().upsertCategories(r) }),
        SyncTable("moneyItems", "money_items", listOf("id"), BackupRows::moneyItemJson, BackupRows::moneyItem, { it.moneyDao().allItems() }, { db, r -> db.moneyDao().upsertItems(r) }),
        SyncTable("moneyEntries", "money_entries", listOf("id"), BackupRows::moneyEntryJson, BackupRows::moneyEntry, { it.moneyDao().allEntries() }, { db, r -> db.moneyDao().upsertEntries(r) }),
        SyncTable("moneyAccounts", "money_accounts", listOf("id"), BackupRows::moneyAccountJson, BackupRows::moneyAccount, { it.moneyDao().allAccounts() }, { db, r -> db.moneyDao().upsertAccounts(r) }),
        SyncTable("moneyTags", "money_tags", listOf("name"), BackupRows::moneyTagJson, BackupRows::moneyTag, { it.moneyDao().allTags() }, { db, r -> db.moneyDao().upsertTags(r) }),
        SyncTable("moneyBudgets", "money_budgets", listOf("id"), BackupRows::moneyBudgetJson, BackupRows::moneyBudget, { it.moneyDao().allBudgets() }, { db, r -> db.moneyDao().upsertBudgets(r) }),
        SyncTable("activityTypes", "activity_types", listOf("id"), BackupRows::activityJson, BackupRows::activity, { it.activityDao().all() }, { db, r -> db.activityDao().upsertAll(r) }),
        SyncTable("moneyLedgers", "money_ledgers", listOf("id"), BackupRows::moneyLedgerJson, BackupRows::moneyLedger, { it.moneyDao().allLedgers() }, { db, r -> db.moneyDao().upsertLedgers(r) }),
    )
}
