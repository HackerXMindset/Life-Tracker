package com.lifetracker.app.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Everything a backup file holds, once it has been read and checked. */
data class BackupData(
    val version: Int,
    val exportedAt: String,
    val entries: List<EntryEntity>,
    val habits: List<HabitEntity> = emptyList(),
    val completions: List<CompletionEntity> = emptyList(),
    val categories: List<CategoryEntity> = emptyList(),
    val todoTags: List<TodoTagEntity> = emptyList(),
    val todos: List<TodoEntity> = emptyList(),
    val notes: List<NoteEntity> = emptyList(),
    val imported: List<ImportedItemEntity> = emptyList(),
    val meals: List<MealEntity> = emptyList(),
    val foodGoals: List<FoodGoalEntity> = emptyList(),
    val water: List<WaterEntity> = emptyList(),
    val activityTypes: List<ActivityTypeEntity> = emptyList(),
    val moneyCategories: List<MoneyCategoryEntity> = emptyList(),
    val moneyItems: List<MoneyItemEntity> = emptyList(),
    val moneyEntries: List<MoneyEntryEntity> = emptyList(),
    val moneyAccounts: List<MoneyAccountEntity> = emptyList(),
    val moneyTags: List<MoneyTagEntity> = emptyList(),
    val moneyBudgets: List<MoneyBudgetEntity> = emptyList(),
    val moneyLedgers: List<MoneyLedgerEntity> = emptyList(),
    val usageSessions: List<UsageSessionEntity> = emptyList(),
    val usageApps: List<UsageAppEntity> = emptyList(),
    val usageCombos: List<UsageComboEntity> = emptyList(),
    val usageStates: List<UsageStateEntity> = emptyList(),
    val calls: List<CallEntity> = emptyList(),
    val chargeSessions: List<ChargeSessionEntity> = emptyList(),
    val stepDays: List<StepDayEntity> = emptyList(),
    val sleepNights: List<SleepNightEntity> = emptyList(),
    val places: List<PlaceEntity> = emptyList(),
    val placeVisits: List<PlaceVisitEntity> = emptyList(),
    val trips: List<TripEntity> = emptyList(),
    val tripPoints: List<TripPointEntity> = emptyList(),
    val rawFixes: List<RawFixEntity> = emptyList(),
    val timelineEdits: List<TimelineEditEntity> = emptyList(),
    val placeCategories: List<PlaceCategoryEntity> = emptyList(),
    val focusSessions: List<FocusSessionEntity> = emptyList(),
    val tripEdits: List<TripEditEntity> = emptyList(),
    val pointNotes: List<PointNoteEntity> = emptyList(),
    val trackingProfiles: List<TrackingProfileEntity> = emptyList(),
    val mapStyles: List<MapStyleEntity> = emptyList(),
    val rules: List<RuleEntity> = emptyList(),
    val goals: List<GoalEntity> = emptyList(),
    val mapAreas: List<MapAreaEntity> = emptyList(),
    val foods: List<FoodEntity> = emptyList(),
    val foodFavourites: List<FoodFavouriteEntity> = emptyList(),
    val savedMeals: List<SavedMealEntity> = emptyList(),
    val nutrients: List<NutrientEntity> = emptyList(),
    val foodNutrients: List<FoodNutrientEntity> = emptyList(),
    val supplements: List<SupplementEntity> = emptyList(),
    val supplementTaken: List<SupplementTakenEntity> = emptyList(),
    val weights: List<WeightEntity> = emptyList(),
    val fasts: List<FastEntity> = emptyList(),
    val batches: List<BatchEntity> = emptyList(),
    val mealPlans: List<MealPlanEntity> = emptyList(),
    val foodTrackers: List<FoodTrackerEntity> = emptyList(),
    val trackerEvents: List<TrackerEventEntity> = emptyList(),
    /** What was saved from Health Connect: every record and every workout route. See [BackupCodec.hcRecordsJson]. */
    val hcRecords: List<HcRecordEntity> = emptyList(),
    val hcRoutes: List<HcRouteEntity> = emptyList(),
    /** Every setting of the app: file name, then key, then value. See [SettingsBackup]. */
    val settings: Map<String, Map<String, Any>> = emptyMap(),
) {
    val isEmpty: Boolean
        get() = entries.isEmpty() && habits.isEmpty() && completions.isEmpty() && categories.isEmpty() &&
            todoTags.isEmpty() && todos.isEmpty() && notes.isEmpty() && meals.isEmpty() && water.isEmpty() &&
            moneyItems.isEmpty() && moneyEntries.isEmpty() && moneyAccounts.isEmpty() && moneyTags.isEmpty() && moneyBudgets.isEmpty() && moneyLedgers.isEmpty() && usageSessions.isEmpty() && calls.isEmpty() &&
            chargeSessions.isEmpty() && stepDays.isEmpty() && sleepNights.isEmpty() && places.isEmpty() && placeVisits.isEmpty() &&
            trips.isEmpty() && tripPoints.isEmpty() && rawFixes.isEmpty() && timelineEdits.isEmpty() && usageCombos.isEmpty() && usageStates.isEmpty() && focusSessions.isEmpty() &&
            tripEdits.isEmpty() && pointNotes.isEmpty() && trackingProfiles.isEmpty() && mapStyles.isEmpty() && rules.isEmpty() && goals.isEmpty() && foods.isEmpty() && foodFavourites.isEmpty() && savedMeals.isEmpty() && nutrients.isEmpty() && foodNutrients.isEmpty() && supplements.isEmpty() && supplementTaken.isEmpty() && weights.isEmpty() && fasts.isEmpty() && batches.isEmpty() && mealPlans.isEmpty() && foodTrackers.isEmpty() && trackerEvents.isEmpty() && mapAreas.isEmpty() && hcRecords.isEmpty() && hcRoutes.isEmpty() && settings.isEmpty()
}

/**
 * The backup file format: plain JSON you can open in any text editor.
 *
 * `version` lets later steps add more data without breaking old backups.
 * Version 1 held only Timeline entries; version 2 adds habits, to-dos, notes
 * and the record of what was imported; version 3 adds meals, food goals and water; version 4 adds your own activities and their goals; version 5 adds money (categories, saved items and entries); version 6 adds phone usage (sessions are stored compactly as [app, start, end]); version 7 adds phone calls (each stored as [number, name, type, start, seconds]); version 8 adds charging sessions (each stored as [start, end, startLevel, endLevel, plug, source, samples, currentSamples, sumMa, sumMv, ongoing]); version 9 adds steps (each day stored as [date, steps, source]) and sleep (each night stored as [date, start, end, source]); version 10 adds places (the ones you named) and place visits (each stored as [id, place, start, end, lat, lng, source, ongoing, ignored]); version 11 adds trips (each stored as [id, start, end, from, to, distance, medianKmh, topKmh, activity, mode, modeSource]) and the position readings of each trip (each stored as [trip, time, lat, lng, accuracy]); version 12 adds every position reading, stored compactly one day at a time (see rawFixesJson); version 13 adds the speed the phone measured to each reading; version 14 adds how sure the app is of each visit (a tenth value in each visit list); version 15 adds what you changed on the Timeline (each stored as [kind, id, start, end, category, hidden, changedAt, label]); version 16 adds the app combinations you named (each stored as an object with id, name, pkgs, activityId and updatedMs); version 17 adds the stretches when the phone was off or its screen stayed off (each stored as [kind, start, end]); version 18 adds the step counter to each trip reading (a sixth value, -1 when not known); version 19 adds an icon to each activity and each app (an "icon" text, left out when there is none); version 21 adds the place categories (each stored as an object with id, name, color, icon, sortOrder and archived); version 22 adds "deduct it from" to money entries and saved items ("source" 0 mine, 1 someone else, 2 not sure, and "paidBy"; left out when it is mine) and an icon to money categories; version 23 adds "deletedAt" and "clearedAt" to habits and "deletedAt" to notes (each left out when 0); version 24 adds the check times of a habit day ("marks"); version 25 adds the ticked steps of a checklist day ("steps"); version 26 adds the focus sessions (each an object with id, habitId, targetMinutes, seconds, completed, startedAtMs, counted and label); version 27 adds the Places and trips remake: more values on each position reading (direction, altitude, battery, steps, source, profile; see rawFixesJson), pause-zone settings on places (left out when off), the edits of trips ("tripEdits"), notes on readings ("pointNotes") and tracking profiles ("trackingProfiles"). version 34 adds the food rebuild: your own foods ("foods"), starred foods ("foodFavourites"), saved meals ("savedMeals") and, on each meal, where it came from and its extra numbers (foodId, fiber100, sugar100, sodium100, sat100, mono100, poly100, animal100, amino; each left out when empty). version 35 adds vitamins and minerals: the list of nutrients ("nutrients"), what you typed for a food ("foodNutrients") and, on each meal, the amounts per 100 g it remembers ("extra"). version 36 adds the rest of the Food tab: supplements ("supplements") and the days they were taken ("supplementTaken"), body weight ("weights"), fasts ("fasts"), meal prep batches ("batches") and meal plans ("mealPlans"). version 38 adds money accounts ("moneyAccounts"), main categories (a "parentId" on a money category) and, on money entries, an account, the account a transfer went into and tags (each left out when empty). version 39 adds the tags you made for money ("moneyTags", each with a name, color and sortOrder). version 41 adds extra money books ("moneyLedgers", each with an id, name, currency, startBalance and sortOrder) and a "ledgerId" on money entries and budgets (left out for the main book). version 40 adds monthly money budgets ("moneyBudgets", each with an id, categoryId (empty for the total), amount and createdAt) and "excludeFromBudget" on money entries (left out when false). version 37 adds custom trackers ("foodTrackers") and each time one was tapped ("trackerEvents"). version 42 adds what was saved from Health Connect ("hcRecords", each [id, type, start, end, source, modifiedMs, data] with the data as base64 text, and "hcRoutes", each [workout id, points, savedMs, data]). A file from a newer version of the app
 * is refused rather than half-read.
 */
object BackupCodec {
    const val APP_NAME = "life-tracker"
    const val FORMAT_VERSION = 42

    fun encode(data: BackupData): String =
        JSONObject()
            .put("app", APP_NAME)
            .put("version", FORMAT_VERSION)
            .put("exportedAt", data.exportedAt)
            .put("entries", array(data.entries, ::entryJson))
            .put("habits", array(data.habits, ::habitJson))
            .put("completions", array(data.completions, ::completionJson))
            .put("categories", array(data.categories, ::categoryJson))
            .put("todoTags", array(data.todoTags, ::todoTagJson))
            .put("todos", array(data.todos, ::todoJson))
            .put("notes", array(data.notes, ::noteJson))
            .put("imported", array(data.imported, ::importedJson))
            .put("meals", array(data.meals, ::mealJson))
            .put("foodGoals", array(data.foodGoals, ::goalJson))
            .put("water", array(data.water, ::waterJson))
            .put("activityTypes", array(data.activityTypes, ::activityJson))
            .put("moneyCategories", array(data.moneyCategories, ::moneyCategoryJson))
            .put("moneyItems", array(data.moneyItems, ::moneyItemJson))
            .put("moneyEntries", array(data.moneyEntries, ::moneyEntryJson))
            .put("moneyAccounts", array(data.moneyAccounts, ::moneyAccountJson))
            .put("moneyTags", array(data.moneyTags, ::moneyTagJson))
            .put("moneyBudgets", array(data.moneyBudgets, ::moneyBudgetJson))
            .put("moneyLedgers", array(data.moneyLedgers, ::moneyLedgerJson))
            .put("usageSessions", sessionsJson(data.usageSessions))
            .put("usageApps", array(data.usageApps, ::usageAppJson))
            .put("calls", callsJson(data.calls))
            .put("chargeSessions", chargeJson(data.chargeSessions))
            .put("stepDays", stepsJson(data.stepDays))
            .put("sleepNights", sleepJson(data.sleepNights))
            .put("places", array(data.places, ::placeJson))
            .put("placeCategories", array(data.placeCategories, ::placeCategoryJson))
            .put("placeVisits", visitsJson(data.placeVisits))
            .put("trips", tripsJson(data.trips))
            .put("tripPoints", tripPointsJson(data.tripPoints))
            .put("rawFixes", rawFixesJson(data.rawFixes))
            .put("timelineEdits", editsJson(data.timelineEdits))
            .put("usageCombos", array(data.usageCombos, ::usageComboJson))
            .put("usageStates", statesJson(data.usageStates))
            .put("focusSessions", array(data.focusSessions, ::focusJson))
            .put("tripEdits", array(data.tripEdits, ::tripEditJson))
            .put("pointNotes", array(data.pointNotes, ::pointNoteJson))
            .put("trackingProfiles", array(data.trackingProfiles, ::profileJson))
            .put("mapStyles", array(data.mapStyles, ::mapStyleJson))
            .put("rules", array(data.rules, ::ruleJson))
            .put("goals", array(data.goals, ::placeGoalJson))
            .put("mapAreas", array(data.mapAreas, ::mapAreaJson))
            .put("foods", array(data.foods, ::foodJson))
            .put("foodFavourites", array(data.foodFavourites, ::foodFavouriteJson))
            .put("savedMeals", array(data.savedMeals, ::savedMealJson))
            .put("nutrients", array(data.nutrients, ::nutrientJson))
            .put("foodNutrients", array(data.foodNutrients, ::foodNutrientJson))
            .put("supplements", array(data.supplements, ::supplementJson))
            .put("supplementTaken", array(data.supplementTaken, ::takenJson))
            .put("weights", array(data.weights, ::weightJson))
            .put("fasts", array(data.fasts, ::fastJson))
            .put("batches", array(data.batches, ::batchJson))
            .put("mealPlans", array(data.mealPlans, ::planJson))
            .put("foodTrackers", array(data.foodTrackers, ::trackerJson))
            .put("trackerEvents", array(data.trackerEvents, ::trackerEventJson))
            .put("hcRecords", hcRecordsJson(data.hcRecords))
            .put("hcRoutes", hcRoutesJson(data.hcRoutes))
            .put("settings", SettingsCodec.toJson(data.settings))
            .toString(2)

    /** Reads a backup. Throws [IllegalArgumentException] with a readable reason if it is not usable. */
    fun decode(text: String): BackupData {
        try {
            val root = JSONObject(text)
            require(root.optString("app") == APP_NAME) { "This is not a Life Tracker backup." }
            val version = root.optInt("version", -1)
            require(version in 1..FORMAT_VERSION) {
                "This backup was made by a newer version of the app. Update the app first."
            }
            return BackupData(
                version = version,
                exportedAt = root.optString("exportedAt"),
                entries = list(root, "entries", required = true, ::entry),
                habits = list(root, "habits", required = false, ::habit),
                completions = list(root, "completions", required = false, ::completion),
                categories = list(root, "categories", required = false, ::category),
                todoTags = list(root, "todoTags", required = false, ::todoTag),
                todos = list(root, "todos", required = false, ::todo),
                notes = list(root, "notes", required = false, ::note),
                imported = list(root, "imported", required = false, ::imported),
                meals = list(root, "meals", required = false, ::meal),
                foodGoals = list(root, "foodGoals", required = false, ::goal),
                water = list(root, "water", required = false, ::waterRow),
                activityTypes = list(root, "activityTypes", required = false, ::activity),
                moneyCategories = list(root, "moneyCategories", required = false, ::moneyCategory),
                moneyItems = list(root, "moneyItems", required = false, ::moneyItem),
                moneyEntries = list(root, "moneyEntries", required = false, ::moneyEntry),
                moneyAccounts = list(root, "moneyAccounts", required = false, ::moneyAccount),
                moneyTags = list(root, "moneyTags", required = false, ::moneyTag),
                moneyBudgets = list(root, "moneyBudgets", required = false, ::moneyBudget),
                moneyLedgers = list(root, "moneyLedgers", required = false, ::moneyLedger),
                usageSessions = sessions(root),
                usageApps = list(root, "usageApps", required = false, ::usageApp),
                calls = calls(root),
                chargeSessions = charges(root),
                stepDays = stepDays(root),
                sleepNights = sleepNights(root),
                places = list(root, "places", required = false, ::place),
                placeCategories = list(root, "placeCategories", required = false, ::placeCategory),
                placeVisits = placeVisits(root),
                trips = trips(root),
                tripPoints = tripPoints(root),
                rawFixes = rawFixes(root),
                timelineEdits = edits(root),
                usageCombos = list(root, "usageCombos", required = false, ::usageCombo),
                usageStates = states(root),
                focusSessions = list(root, "focusSessions", required = false, ::focus),
                tripEdits = list(root, "tripEdits", required = false, ::tripEdit),
                pointNotes = list(root, "pointNotes", required = false, ::pointNote),
                trackingProfiles = list(root, "trackingProfiles", required = false, ::profile),
                mapStyles = list(root, "mapStyles", required = false, ::mapStyle),
                rules = list(root, "rules", required = false, ::rule),
                goals = list(root, "goals", required = false, ::placeGoal),
                mapAreas = list(root, "mapAreas", required = false, ::mapArea),
                foods = list(root, "foods", required = false, ::food),
                foodFavourites = list(root, "foodFavourites", required = false, ::foodFavourite),
                savedMeals = list(root, "savedMeals", required = false, ::savedMeal),
                nutrients = list(root, "nutrients", required = false, ::nutrient),
                foodNutrients = list(root, "foodNutrients", required = false, ::foodNutrient),
                supplements = list(root, "supplements", required = false, ::supplement),
                supplementTaken = list(root, "supplementTaken", required = false, ::taken),
                weights = list(root, "weights", required = false, ::weight),
                fasts = list(root, "fasts", required = false, ::fast),
                batches = list(root, "batches", required = false, ::batch),
                mealPlans = list(root, "mealPlans", required = false, ::plan),
                foodTrackers = list(root, "foodTrackers", required = false, ::tracker),
                trackerEvents = list(root, "trackerEvents", required = false, ::trackerEvent),
                hcRecords = hcRecords(root),
                hcRoutes = hcRoutes(root),
                settings = SettingsCodec.fromJson(root.optJSONObject("settings")),
            )
        } catch (e: JSONException) {
            throw IllegalArgumentException("This file is damaged or is not a backup.")
        }
    }

    private fun <T> array(items: List<T>, convert: (T) -> JSONObject): JSONArray {
        val out = JSONArray()
        for (item in items) out.put(convert(item))
        return out
    }

    private fun <T> list(root: JSONObject, key: String, required: Boolean, convert: (JSONObject) -> T): List<T> {
        val array = if (required) root.getJSONArray(key) else root.optJSONArray(key) ?: return emptyList()
        return (0 until array.length()).map { convert(array.getJSONObject(it)) }
    }

    private fun JSONObject.textOrNull(key: String): String? = if (isNull(key)) null else getString(key)
    private fun JSONObject.intOrNull(key: String): Int? = if (isNull(key)) null else getInt(key)

    private fun entryJson(e: EntryEntity) = JSONObject()
        .put("id", e.id).put("date", e.date).put("startMinute", e.startMinute)
        .put("endMinute", e.endMinute ?: JSONObject.NULL)
        .put("category", e.category).put("title", e.title).put("note", e.note)

    private fun entry(o: JSONObject) = EntryEntity(
        id = o.getLong("id"),
        date = o.getString("date"),
        startMinute = o.getInt("startMinute"),
        endMinute = o.intOrNull("endMinute"),
        category = o.getString("category"),
        title = o.getString("title"),
        note = o.optString("note", ""),
    )

    private fun habitJson(h: HabitEntity) = JSONObject()
        .put("id", h.id).put("name", h.name).put("icon", h.icon).put("category", h.category)
        .put("color", h.color).put("kind", h.kind).put("quantKind", h.quantKind)
        .put("unitLabel", h.unitLabel).put("target", h.target).put("step", h.step)
        .put("anyAmount", h.anyAmount).put("startMinute", h.startMinute)
        .put("durationMinutes", h.durationMinutes).put("startedOn", h.startedOn)
        .put("archived", h.archived).put("sortOrder", h.sortOrder).put("raw", h.raw)
        .also { if (h.deletedAt != 0L) it.put("deletedAt", h.deletedAt); if (h.clearedAt != 0L) it.put("clearedAt", h.clearedAt) }

    private fun habit(o: JSONObject) = HabitEntity(
        id = o.getString("id"),
        name = o.getString("name"),
        icon = o.getString("icon"),
        category = o.getString("category"),
        color = o.getLong("color"),
        kind = o.getInt("kind"),
        quantKind = o.getInt("quantKind"),
        unitLabel = o.getString("unitLabel"),
        target = o.getDouble("target"),
        step = o.getDouble("step"),
        anyAmount = o.getBoolean("anyAmount"),
        startMinute = o.getInt("startMinute"),
        durationMinutes = o.getInt("durationMinutes"),
        startedOn = o.getString("startedOn"),
        archived = o.getBoolean("archived"),
        sortOrder = o.getInt("sortOrder"),
        raw = o.getString("raw"),
        deletedAt = o.optLong("deletedAt", 0L),
        clearedAt = o.optLong("clearedAt", 0L),
    )

    private fun completionJson(c: CompletionEntity) = JSONObject()
        .put("habitId", c.habitId).put("date", c.date).put("count", c.count)
        .put("minuteOfDay", c.minuteOfDay ?: JSONObject.NULL)
        .put("marks", c.marks)
        .put("steps", c.steps)

    private fun completion(o: JSONObject) = CompletionEntity(
        habitId = o.getString("habitId"),
        date = o.getString("date"),
        count = o.getDouble("count"),
        minuteOfDay = o.intOrNull("minuteOfDay"),
        marks = o.optString("marks", ""),
        steps = o.optString("steps", ""),
    )

    private fun categoryJson(c: CategoryEntity) = JSONObject()
        .put("id", c.id).put("name", c.name).put("color", c.color).put("sortOrder", c.sortOrder)

    private fun category(o: JSONObject) = CategoryEntity(
        id = o.getString("id"),
        name = o.getString("name"),
        color = o.getLong("color"),
        sortOrder = o.getInt("sortOrder"),
    )

    private fun todoTagJson(t: TodoTagEntity) = JSONObject()
        .put("id", t.id).put("name", t.name).put("color", t.color).put("kind", t.kind)
        .put("sortOrder", t.sortOrder)

    private fun todoTag(o: JSONObject) = TodoTagEntity(
        id = o.getString("id"),
        name = o.getString("name"),
        color = o.getLong("color"),
        kind = o.getString("kind"),
        sortOrder = o.getInt("sortOrder"),
    )

    private fun todoJson(t: TodoEntity) = JSONObject()
        .put("id", t.id).put("text", t.text).put("done", t.done)
        .put("date", t.date ?: JSONObject.NULL).put("minutes", t.minutes ?: JSONObject.NULL)
        .put("estimate", t.estimate ?: JSONObject.NULL).put("priority", t.priority)
        .put("project", t.project).put("createdAt", t.createdAt)
        .put("doneAt", t.doneAt ?: JSONObject.NULL).put("raw", t.raw)

    private fun todo(o: JSONObject) = TodoEntity(
        id = o.getString("id"),
        text = o.getString("text"),
        done = o.getBoolean("done"),
        date = o.textOrNull("date"),
        minutes = o.intOrNull("minutes"),
        estimate = o.intOrNull("estimate"),
        priority = o.getInt("priority"),
        project = o.getString("project"),
        createdAt = o.getString("createdAt"),
        doneAt = o.textOrNull("doneAt"),
        raw = o.getString("raw"),
    )

    private fun noteJson(n: NoteEntity) = JSONObject()
        .put("id", n.id).put("habitId", n.habitId).put("date", n.date).put("type", n.type)
        .put("text", n.text).put("minutes", n.minutes ?: JSONObject.NULL).put("createdAt", n.createdAt)
        .also { if (n.deletedAt != 0L) it.put("deletedAt", n.deletedAt) }

    private fun note(o: JSONObject) = NoteEntity(
        id = o.getString("id"),
        habitId = o.getString("habitId"),
        date = o.getString("date"),
        type = o.getInt("type"),
        text = o.getString("text"),
        minutes = o.intOrNull("minutes"),
        createdAt = o.getString("createdAt"),
        deletedAt = o.optLong("deletedAt", 0L),
    )

    private fun importedJson(i: ImportedItemEntity) = JSONObject()
        .put("source", i.source).put("sourceId", i.sourceId).put("entryId", i.entryId)

    private fun imported(o: JSONObject) = ImportedItemEntity(
        source = o.getString("source"),
        sourceId = o.getString("sourceId"),
        entryId = o.getLong("entryId"),
    )

    private fun mealJson(m: MealEntity): JSONObject {
        val o = JSONObject()
            .put("id", m.id).put("date", m.date).put("minuteOfDay", m.minuteOfDay).put("mealType", m.mealType)
            .put("name", m.name).put("grams", m.grams).put("kcal100", m.kcal100).put("carbs100", m.carbs100)
            .put("fat100", m.fat100).put("protein100", m.protein100).put("source", m.source).put("raw", m.raw)
        // Version 34: where the meal came from and its extra numbers; left out when empty.
        if (m.foodId.isNotEmpty()) o.put("foodId", m.foodId)
        if (m.fiber100 != 0.0) o.put("fiber100", m.fiber100)
        if (m.sugar100 != 0.0) o.put("sugar100", m.sugar100)
        if (m.sodium100 != 0.0) o.put("sodium100", m.sodium100)
        if (m.sat100 != 0.0) o.put("sat100", m.sat100)
        if (m.mono100 != 0.0) o.put("mono100", m.mono100)
        if (m.poly100 != 0.0) o.put("poly100", m.poly100)
        if (m.animal100 != 0.0) o.put("animal100", m.animal100)
        if (m.amino.isNotEmpty()) o.put("amino", m.amino)
        if (m.extra.isNotEmpty()) o.put("extra", m.extra)
        return o
    }

    private fun meal(o: JSONObject) = MealEntity(
        id = o.getString("id"),
        date = o.getString("date"),
        minuteOfDay = o.getInt("minuteOfDay"),
        mealType = o.getString("mealType"),
        name = o.getString("name"),
        grams = o.getDouble("grams"),
        kcal100 = o.getDouble("kcal100"),
        carbs100 = o.getDouble("carbs100"),
        fat100 = o.getDouble("fat100"),
        protein100 = o.getDouble("protein100"),
        source = o.getString("source"),
        raw = o.getString("raw"),
        foodId = o.optString("foodId", ""),
        fiber100 = o.optDouble("fiber100", 0.0),
        sugar100 = o.optDouble("sugar100", 0.0),
        sodium100 = o.optDouble("sodium100", 0.0),
        sat100 = o.optDouble("sat100", 0.0),
        mono100 = o.optDouble("mono100", 0.0),
        poly100 = o.optDouble("poly100", 0.0),
        animal100 = o.optDouble("animal100", 0.0),
        amino = o.optString("amino", ""),
        extra = o.optString("extra", ""),
    )

    private fun foodJson(f: FoodEntity): JSONObject {
        val o = JSONObject().put("id", f.id).put("name", f.name).put("kcal100", f.kcal100).put("protein100", f.protein100)
            .put("carbs100", f.carbs100).put("fat100", f.fat100)
        fun opt(key: String, v: Double) { if (v != 0.0) o.put(key, v) }
        opt("fiber100", f.fiber100); opt("sugar100", f.sugar100); opt("sodium100", f.sodium100); opt("sat100", f.sat100)
        opt("mono100", f.mono100); opt("poly100", f.poly100); opt("animal100", f.animal100)
        if (f.amino.isNotEmpty()) o.put("amino", f.amino)
        if (f.liquid) o.put("liquid", true)
        if (f.portionKind.isNotEmpty()) o.put("portionKind", f.portionKind)
        opt("portionGrams", f.portionGrams)
        if (f.category.isNotEmpty()) o.put("category", f.category)
        opt("cookedYield", f.cookedYield)
        if (f.createdMs != 0L) o.put("createdMs", f.createdMs)
        if (f.deletedMs != 0L) o.put("deletedMs", f.deletedMs)
        return o
    }

    private fun food(o: JSONObject) = FoodEntity(
        id = o.getString("id"), name = o.getString("name"), kcal100 = o.getDouble("kcal100"),
        protein100 = o.getDouble("protein100"), carbs100 = o.getDouble("carbs100"), fat100 = o.getDouble("fat100"),
        fiber100 = o.optDouble("fiber100", 0.0), sugar100 = o.optDouble("sugar100", 0.0),
        sodium100 = o.optDouble("sodium100", 0.0), sat100 = o.optDouble("sat100", 0.0), mono100 = o.optDouble("mono100", 0.0),
        poly100 = o.optDouble("poly100", 0.0), animal100 = o.optDouble("animal100", 0.0), amino = o.optString("amino", ""),
        liquid = o.optBoolean("liquid", false), portionKind = o.optString("portionKind", ""),
        portionGrams = o.optDouble("portionGrams", 0.0), category = o.optString("category", ""),
        cookedYield = o.optDouble("cookedYield", 0.0), createdMs = o.optLong("createdMs", 0L), deletedMs = o.optLong("deletedMs", 0L),
    )

    private fun nutrientJson(n: NutrientEntity) = JSONObject()
        .put("id", n.id).put("name", n.name).put("unit", n.unit).put("group", n.group).put("target", n.target)
        .put("hidden", n.hidden).put("builtIn", n.builtIn).put("sortOrder", n.sortOrder)

    private fun nutrient(o: JSONObject) = NutrientEntity(
        id = o.getString("id"), name = o.getString("name"), unit = o.getString("unit"), group = o.getString("group"),
        target = o.optDouble("target", 0.0), hidden = o.optBoolean("hidden", false), builtIn = o.optBoolean("builtIn", false),
        sortOrder = o.optInt("sortOrder", 0),
    )

    private fun foodNutrientJson(n: FoodNutrientEntity) =
        JSONObject().put("foodRef", n.foodRef).put("nutrientId", n.nutrientId).put("amount100", n.amount100)

    private fun foodNutrient(o: JSONObject) =
        FoodNutrientEntity(o.getString("foodRef"), o.getString("nutrientId"), o.getDouble("amount100"))

    private fun supplementJson(s: SupplementEntity): JSONObject {
        val o = JSONObject().put("id", s.id).put("name", s.name)
        if (s.dose.isNotEmpty()) o.put("dose", s.dose)
        if (s.atMinute >= 0) o.put("atMinute", s.atMinute)
        if (s.weekdays != 0) o.put("weekdays", s.weekdays)
        if (s.everyDays > 1) o.put("everyDays", s.everyDays)
        if (s.fromDate.isNotEmpty()) o.put("fromDate", s.fromDate)
        if (s.untilDate.isNotEmpty()) o.put("untilDate", s.untilDate)
        if (s.sortOrder != 0) o.put("sortOrder", s.sortOrder)
        if (s.archived) o.put("archived", true)
        return o
    }

    private fun supplement(o: JSONObject) = SupplementEntity(
        id = o.getString("id"), name = o.getString("name"), dose = o.optString("dose", ""), atMinute = o.optInt("atMinute", -1),
        weekdays = o.optInt("weekdays", 0), everyDays = o.optInt("everyDays", 1), fromDate = o.optString("fromDate", ""),
        untilDate = o.optString("untilDate", ""), sortOrder = o.optInt("sortOrder", 0), archived = o.optBoolean("archived", false),
    )

    private fun takenJson(t: SupplementTakenEntity) =
        JSONObject().put("supplementId", t.supplementId).put("date", t.date).put("minuteOfDay", t.minuteOfDay)

    private fun taken(o: JSONObject) = SupplementTakenEntity(o.getString("supplementId"), o.getString("date"), o.optInt("minuteOfDay", 0))

    private fun weightJson(w: WeightEntity) = JSONObject().put("date", w.date).put("kg", w.kg)

    private fun weight(o: JSONObject) = WeightEntity(o.getString("date"), o.getDouble("kg"))

    private fun fastJson(f: FastEntity) =
        JSONObject().put("id", f.id).put("startMs", f.startMs).put("endMs", f.endMs).put("goalHours", f.goalHours)

    private fun fast(o: JSONObject) = FastEntity(o.getString("id"), o.getLong("startMs"), o.getLong("endMs"), o.optInt("goalHours", 16))

    private fun batchJson(b: BatchEntity): JSONObject {
        val o = JSONObject().put("id", b.id).put("name", b.name).put("items", b.items).put("createdMs", b.createdMs)
            .put("leftGrams", b.leftGrams).put("portions", b.portions)
        if (b.cookedGrams > 0) o.put("cookedGrams", b.cookedGrams)
        if (b.deletedMs != 0L) o.put("deletedMs", b.deletedMs)
        return o
    }

    private fun batch(o: JSONObject) = BatchEntity(
        id = o.getString("id"), name = o.getString("name"), items = o.optString("items", ""), createdMs = o.optLong("createdMs", 0L),
        cookedGrams = o.optDouble("cookedGrams", 0.0), leftGrams = o.optDouble("leftGrams", 0.0), portions = o.optInt("portions", 4),
        deletedMs = o.optLong("deletedMs", 0L),
    )

    private fun planJson(p: MealPlanEntity): JSONObject {
        val o = JSONObject().put("id", p.id).put("name", p.name)
        if (p.breakfast.isNotEmpty()) o.put("breakfast", p.breakfast)
        if (p.lunch.isNotEmpty()) o.put("lunch", p.lunch)
        if (p.dinner.isNotEmpty()) o.put("dinner", p.dinner)
        if (p.snack.isNotEmpty()) o.put("snack", p.snack)
        if (p.createdMs != 0L) o.put("createdMs", p.createdMs)
        if (p.deletedMs != 0L) o.put("deletedMs", p.deletedMs)
        return o
    }

    private fun plan(o: JSONObject) = MealPlanEntity(
        id = o.getString("id"), name = o.getString("name"), breakfast = o.optString("breakfast", ""), lunch = o.optString("lunch", ""),
        dinner = o.optString("dinner", ""), snack = o.optString("snack", ""), createdMs = o.optLong("createdMs", 0L),
        deletedMs = o.optLong("deletedMs", 0L),
    )

    private fun trackerJson(t: FoodTrackerEntity): JSONObject {
        val o = JSONObject().put("id", t.id).put("name", t.name).put("color", t.color)
        if (t.icon.isNotEmpty()) o.put("icon", t.icon)
        if (t.sortOrder != 0) o.put("sortOrder", t.sortOrder)
        if (t.archived) o.put("archived", true)
        return o
    }

    private fun tracker(o: JSONObject) = FoodTrackerEntity(
        id = o.getString("id"), name = o.getString("name"), icon = o.optString("icon", ""), color = o.optLong("color", 0xFF5B5FC7L),
        sortOrder = o.optInt("sortOrder", 0), archived = o.optBoolean("archived", false),
    )

    private fun trackerEventJson(e: TrackerEventEntity): JSONObject {
        val o = JSONObject().put("id", e.id).put("trackerId", e.trackerId).put("date", e.date).put("minuteOfDay", e.minuteOfDay)
        if (e.note.isNotEmpty()) o.put("note", e.note)
        return o
    }

    private fun trackerEvent(o: JSONObject) =
        TrackerEventEntity(o.getString("id"), o.getString("trackerId"), o.getString("date"), o.optInt("minuteOfDay", 0), o.optString("note", ""))

    private fun foodFavouriteJson(f: FoodFavouriteEntity) = JSONObject().put("foodId", f.foodId).put("addedMs", f.addedMs)

    private fun foodFavourite(o: JSONObject) = FoodFavouriteEntity(foodId = o.getString("foodId"), addedMs = o.optLong("addedMs", 0L))

    private fun savedMealJson(m: SavedMealEntity): JSONObject {
        val o = JSONObject().put("id", m.id).put("name", m.name).put("items", m.items)
        if (m.color != 0L) o.put("color", m.color)
        if (m.createdMs != 0L) o.put("createdMs", m.createdMs)
        if (m.deletedMs != 0L) o.put("deletedMs", m.deletedMs)
        return o
    }

    private fun savedMeal(o: JSONObject) = SavedMealEntity(
        id = o.getString("id"), name = o.getString("name"), items = o.getString("items"), color = o.optLong("color", 0L),
        createdMs = o.optLong("createdMs", 0L), deletedMs = o.optLong("deletedMs", 0L),
    )

    private fun goalJson(g: FoodGoalEntity) = JSONObject()
        .put("date", g.date).put("kcal", g.kcal).put("carbs", g.carbs).put("fat", g.fat).put("protein", g.protein)

    private fun goal(o: JSONObject) = FoodGoalEntity(
        date = o.getString("date"),
        kcal = o.getDouble("kcal"),
        carbs = o.getDouble("carbs"),
        fat = o.getDouble("fat"),
        protein = o.getDouble("protein"),
    )

    private fun waterJson(w: WaterEntity) = JSONObject().put("date", w.date).put("ml", w.ml)

    private fun waterRow(o: JSONObject) = WaterEntity(date = o.getString("date"), ml = o.getInt("ml"))

    private fun activityJson(a: ActivityTypeEntity) = JSONObject()
        .put("id", a.id).put("name", a.name).put("color", a.color).put("goalMinutes", a.goalMinutes)
        .put("goalKind", a.goalKind).put("archived", a.archived).put("sortOrder", a.sortOrder).put("icon", a.icon)

    private fun activity(o: JSONObject) = ActivityTypeEntity(
        id = o.getString("id"),
        name = o.getString("name"),
        color = o.getLong("color"),
        goalMinutes = o.getInt("goalMinutes"),
        goalKind = o.getInt("goalKind"),
        archived = o.getBoolean("archived"),
        sortOrder = o.getInt("sortOrder"),
        icon = o.optString("icon", ""),
    )

    private fun moneyCategoryJson(c: MoneyCategoryEntity) = JSONObject()
        .put("id", c.id).put("name", c.name).put("color", c.color).put("kind", c.kind)
        .put("sortOrder", c.sortOrder).put("archived", c.archived)
        .also {
            if (c.icon.isNotEmpty()) it.put("icon", c.icon)
            if (c.parentId.isNotEmpty()) it.put("parentId", c.parentId)
        }

    private fun moneyCategory(o: JSONObject) = MoneyCategoryEntity(
        id = o.getString("id"),
        name = o.getString("name"),
        color = o.getLong("color"),
        kind = o.getInt("kind"),
        sortOrder = o.getInt("sortOrder"),
        archived = o.getBoolean("archived"),
        icon = o.optString("icon", ""),
        parentId = o.optString("parentId", ""),
    )

    private fun moneyLedgerJson(l: MoneyLedgerEntity) = JSONObject()
        .put("id", l.id).put("name", l.name).put("currency", l.currency).put("startBalance", l.startBalance).put("sortOrder", l.sortOrder)

    private fun moneyLedger(o: JSONObject) = MoneyLedgerEntity(
        id = o.getString("id"),
        name = o.getString("name"),
        currency = o.optString("currency", "₹"),
        startBalance = o.optDouble("startBalance", 0.0),
        sortOrder = o.optInt("sortOrder", 0),
    )

    private fun moneyBudgetJson(b: MoneyBudgetEntity) = JSONObject()
        .put("id", b.id).put("categoryId", b.categoryId).put("amount", b.amount).put("createdAt", b.createdAt)
        .also { if (b.ledgerId.isNotEmpty()) it.put("ledgerId", b.ledgerId) }

    private fun moneyBudget(o: JSONObject) = MoneyBudgetEntity(
        id = o.getString("id"),
        categoryId = o.optString("categoryId", ""),
        amount = o.getDouble("amount"),
        createdAt = o.optLong("createdAt", 0L),
        ledgerId = o.optString("ledgerId", ""),
    )

    private fun moneyTagJson(t: MoneyTagEntity) = JSONObject()
        .put("name", t.name).put("color", t.color).put("sortOrder", t.sortOrder)

    private fun moneyTag(o: JSONObject) = MoneyTagEntity(
        name = o.getString("name"),
        color = o.optLong("color", 0xFF2196F3L),
        sortOrder = o.optInt("sortOrder", 0),
    )

    private fun moneyAccountJson(a: MoneyAccountEntity) = JSONObject()
        .put("id", a.id).put("name", a.name).put("type", a.type).put("color", a.color)
        .put("sortOrder", a.sortOrder).put("archived", a.archived).put("startBalance", a.startBalance)

    private fun moneyAccount(o: JSONObject) = MoneyAccountEntity(
        id = o.getString("id"),
        name = o.getString("name"),
        type = o.optString("type", "other"),
        color = o.optLong("color", 0xFF6B6B6BL),
        sortOrder = o.optInt("sortOrder", 0),
        archived = o.optBoolean("archived", false),
        startBalance = o.optDouble("startBalance", 0.0),
    )

    private fun moneyItemJson(i: MoneyItemEntity) = JSONObject()
        .put("id", i.id).put("name", i.name).put("kind", i.kind).put("categoryId", i.categoryId)
        .put("amount", i.amount).put("type", i.type).put("chargeDay", i.chargeDay)
        .put("startDate", i.startDate).put("endDate", i.endDate).put("lastPosted", i.lastPosted)
        .put("archived", i.archived).put("sortOrder", i.sortOrder)
        .also { if (i.source != SOURCE_MINE) it.put("source", i.source); if (i.paidBy.isNotEmpty()) it.put("paidBy", i.paidBy) }

    private fun moneyItem(o: JSONObject) = MoneyItemEntity(
        id = o.getString("id"),
        name = o.getString("name"),
        kind = o.getInt("kind"),
        categoryId = o.getString("categoryId"),
        amount = o.getDouble("amount"),
        type = o.getInt("type"),
        chargeDay = o.getInt("chargeDay"),
        startDate = o.getString("startDate"),
        endDate = o.getString("endDate"),
        lastPosted = o.getString("lastPosted"),
        archived = o.getBoolean("archived"),
        sortOrder = o.getInt("sortOrder"),
        source = o.optInt("source", SOURCE_MINE),
        paidBy = o.optString("paidBy", ""),
    )

    private fun moneyEntryJson(e: MoneyEntryEntity) = JSONObject()
        .put("id", e.id).put("date", e.date).put("kind", e.kind).put("categoryId", e.categoryId)
        .put("name", e.name).put("amount", e.amount).put("note", e.note).put("itemId", e.itemId)
        .also {
            if (e.source != SOURCE_MINE) it.put("source", e.source)
            if (e.paidBy.isNotEmpty()) it.put("paidBy", e.paidBy)
            if (e.person.isNotEmpty()) it.put("person", e.person)
            if (e.accountId.isNotEmpty()) it.put("accountId", e.accountId)
            if (e.toAccountId.isNotEmpty()) it.put("toAccountId", e.toAccountId)
            if (e.tags.isNotEmpty()) it.put("tags", e.tags)
            if (e.excludeFromBudget) it.put("excludeFromBudget", true)
            if (e.ledgerId.isNotEmpty()) it.put("ledgerId", e.ledgerId)
        }

    private fun moneyEntry(o: JSONObject) = MoneyEntryEntity(
        id = o.getString("id"),
        date = o.getString("date"),
        kind = o.getInt("kind"),
        categoryId = o.getString("categoryId"),
        name = o.getString("name"),
        amount = o.getDouble("amount"),
        note = o.getString("note"),
        itemId = o.getString("itemId"),
        source = o.optInt("source", SOURCE_MINE),
        paidBy = o.optString("paidBy", ""),
        person = o.optString("person", ""),
        accountId = o.optString("accountId", ""),
        toAccountId = o.optString("toAccountId", ""),
        tags = o.optString("tags", ""),
        excludeFromBudget = o.optBoolean("excludeFromBudget", false),
        ledgerId = o.optString("ledgerId", ""),
    )

    // Sessions are the biggest part of a backup, so each is one short list: [app, start, end].
    private fun sessionsJson(list: List<UsageSessionEntity>): JSONArray {
        val out = JSONArray()
        for (s in list) out.put(JSONArray().put(s.pkg).put(s.startMs).put(s.endMs))
        return out
    }

    private fun sessions(root: JSONObject): List<UsageSessionEntity> {
        val array = root.optJSONArray("usageSessions") ?: return emptyList()
        return (0 until array.length()).map {
            val row = array.getJSONArray(it)
            val pkg = row.getString(0)
            val start = row.getLong(1)
            UsageSessionEntity(UsageSessionEntity.idFor(pkg, start), pkg, start, row.getLong(2))
        }
    }

    private fun usageAppJson(a: UsageAppEntity) = JSONObject()
        .put("pkg", a.pkg).put("label", a.label).put("activityId", a.activityId).put("ignored", a.ignored).put("icon", a.icon)

    private fun usageApp(o: JSONObject) = UsageAppEntity(
        pkg = o.getString("pkg"),
        label = o.getString("label"),
        activityId = o.getString("activityId"),
        ignored = o.getBoolean("ignored"),
        icon = o.optString("icon", ""),
    )

    // Off periods are one short list each: [kind, start, end].
    private fun statesJson(list: List<UsageStateEntity>): JSONArray {
        val out = JSONArray()
        for (s in list) out.put(JSONArray().put(s.kind).put(s.startMs).put(s.endMs))
        return out
    }

    private fun states(root: JSONObject): List<UsageStateEntity> {
        val array = root.optJSONArray("usageStates") ?: return emptyList()
        return (0 until array.length()).map {
            val r = array.getJSONArray(it)
            val kind = r.getString(0)
            val start = r.getLong(1)
            UsageStateEntity(UsageStateEntity.idFor(kind, start), kind, start, r.getLong(2))
        }
    }

    private fun usageComboJson(c: UsageComboEntity) = JSONObject()
        .put("id", c.id).put("name", c.name).put("pkgs", c.pkgs).put("activityId", c.activityId).put("updatedMs", c.updatedMs)

    private fun usageCombo(o: JSONObject) = UsageComboEntity(
        id = o.getString("id"),
        name = o.getString("name"),
        pkgs = o.getString("pkgs"),
        activityId = o.getString("activityId"),
        updatedMs = o.optLong("updatedMs", 0L),
    )

    // Calls are one short list each: [number, name, type, start, seconds].
    private fun callsJson(list: List<CallEntity>): JSONArray {
        val out = JSONArray()
        for (c in list) out.put(JSONArray().put(c.number).put(c.name).put(c.type).put(c.startMs).put(c.durationSec))
        return out
    }

    private fun calls(root: JSONObject): List<CallEntity> {
        val array = root.optJSONArray("calls") ?: return emptyList()
        return (0 until array.length()).map {
            val row = array.getJSONArray(it)
            val number = row.getString(0)
            val start = row.getLong(3)
            CallEntity(CallStats.idFor(start, number), number, row.getString(1), row.getInt(2), start, row.getInt(4))
        }
    }

    // Charging sessions are one short list each: [start, end, startLevel, endLevel, plug, source, samples, currentSamples, sumMa, sumMv, ongoing].
    private fun chargeJson(list: List<ChargeSessionEntity>): JSONArray {
        val out = JSONArray()
        for (c in list) {
            out.put(
                JSONArray().put(c.startMs).put(c.endMs).put(c.startLevel).put(c.endLevel).put(c.plugType).put(c.source)
                    .put(c.samples).put(c.currentSamples).put(c.sumMa).put(c.sumMv).put(if (c.ongoing) 1 else 0),
            )
        }
        return out
    }

    private fun charges(root: JSONObject): List<ChargeSessionEntity> {
        val array = root.optJSONArray("chargeSessions") ?: return emptyList()
        return (0 until array.length()).map {
            val r = array.getJSONArray(it)
            ChargeSessionEntity(
                id = r.getLong(0).toString(),
                startMs = r.getLong(0),
                endMs = r.getLong(1),
                startLevel = r.getInt(2),
                endLevel = r.getInt(3),
                plugType = r.getInt(4),
                source = r.getString(5),
                samples = r.getInt(6),
                currentSamples = r.getInt(7),
                sumMa = r.getLong(8),
                sumMv = r.getLong(9),
                ongoing = r.getInt(10) == 1,
            )
        }
    }

    // Steps are one short list per day: [date, steps, source].
    private fun stepsJson(list: List<StepDayEntity>): JSONArray {
        val out = JSONArray()
        for (d in list) out.put(JSONArray().put(d.date).put(d.steps).put(d.source))
        return out
    }

    private fun stepDays(root: JSONObject): List<StepDayEntity> {
        val array = root.optJSONArray("stepDays") ?: return emptyList()
        return (0 until array.length()).map {
            val r = array.getJSONArray(it)
            StepDayEntity(r.getString(0), r.getInt(1), r.getString(2))
        }
    }

    // Health Connect archive: the gzip data of each record travels as base64 text.
    private fun hcRecordsJson(list: List<HcRecordEntity>): JSONArray {
        val out = JSONArray()
        val b64 = java.util.Base64.getEncoder()
        for (r in list) out.put(JSONArray().put(r.id).put(r.type).put(r.startMs).put(r.endMs).put(r.source).put(r.modifiedMs).put(b64.encodeToString(r.data)))
        return out
    }

    private fun hcRecords(root: JSONObject): List<HcRecordEntity> {
        val array = root.optJSONArray("hcRecords") ?: return emptyList()
        val b64 = java.util.Base64.getDecoder()
        return (0 until array.length()).map {
            val r = array.getJSONArray(it)
            HcRecordEntity(r.getString(0), r.getString(1), r.getLong(2), r.getLong(3), r.getString(4), r.getLong(5), b64.decode(r.getString(6)))
        }
    }

    private fun hcRoutesJson(list: List<HcRouteEntity>): JSONArray {
        val out = JSONArray()
        val b64 = java.util.Base64.getEncoder()
        for (r in list) out.put(JSONArray().put(r.sessionId).put(r.points).put(r.savedMs).put(b64.encodeToString(r.data)))
        return out
    }

    private fun hcRoutes(root: JSONObject): List<HcRouteEntity> {
        val array = root.optJSONArray("hcRoutes") ?: return emptyList()
        val b64 = java.util.Base64.getDecoder()
        return (0 until array.length()).map {
            val r = array.getJSONArray(it)
            HcRouteEntity(r.getString(0), r.getInt(1), b64.decode(r.getString(3)), r.getLong(2))
        }
    }

    // Sleep is one short list per night: [date, start, end, source], then (from a band) the minutes really asleep and a line about the stages.
    private fun sleepJson(list: List<SleepNightEntity>): JSONArray {
        val out = JSONArray()
        for (n in list) {
            val row = JSONArray().put(n.date).put(n.startMs).put(n.endMs).put(n.source)
            if (n.asleepMin >= 0 || n.detail.isNotEmpty()) row.put(n.asleepMin).put(n.detail)
            out.put(row)
        }
        return out
    }

    private fun sleepNights(root: JSONObject): List<SleepNightEntity> {
        val array = root.optJSONArray("sleepNights") ?: return emptyList()
        return (0 until array.length()).map {
            val r = array.getJSONArray(it)
            SleepNightEntity(r.getString(0), r.getLong(1), r.getLong(2), r.getString(3), r.optInt(4, -1), r.optString(5, ""))
        }
    }

    private fun focusJson(f: FocusSessionEntity) = JSONObject()
        .put("id", f.id).put("habitId", f.habitId).put("targetMinutes", f.targetMinutes).put("seconds", f.seconds)
        .put("completed", f.completed).put("startedAtMs", f.startedAtMs).put("counted", f.counted).put("label", f.label)

    private fun focus(o: JSONObject) = FocusSessionEntity(
        id = o.getString("id"),
        habitId = o.optString("habitId", ""),
        targetMinutes = o.optInt("targetMinutes", 0),
        seconds = o.getInt("seconds"),
        completed = o.optBoolean("completed", false),
        startedAtMs = o.getLong("startedAtMs"),
        counted = o.optBoolean("counted", false),
        label = o.optString("label", ""),
    )

    private fun placeCategoryJson(c: PlaceCategoryEntity) = JSONObject()
        .put("id", c.id).put("name", c.name).put("color", c.color).put("icon", c.icon)
        .put("sortOrder", c.sortOrder).put("archived", c.archived)

    private fun placeCategory(o: JSONObject) = PlaceCategoryEntity(
        id = o.getString("id"),
        name = o.getString("name"),
        color = o.getLong("color"),
        icon = o.optString("icon", ""),
        sortOrder = o.getInt("sortOrder"),
        archived = o.getBoolean("archived"),
    )

    private fun placeJson(p: PlaceEntity) = JSONObject()
        .put("id", p.id).put("name", p.name).put("kind", p.kind).put("lat", p.lat).put("lng", p.lng)
        .put("radiusM", p.radiusM).put("archived", p.archived).put("createdMs", p.createdMs)
        .also { o ->
            // The pause-zone settings are left out while they are all off (version 27).
            if (p.pauseHere) o.put("pauseHere", true)
            if (p.pauseWifi.isNotEmpty()) o.put("pauseWifi", p.pauseWifi)
            if (p.pauseMotionless) o.put("pauseMotionless", true)
            if (p.heartbeatMin != 0) o.put("heartbeatMin", p.heartbeatMin)
            if (p.entryDelaySec != -1) o.put("entryDelaySec", p.entryDelaySec)
            // A drawn area and a deleted place (version 32).
            if (p.polygon.isNotEmpty()) o.put("polygon", p.polygon)
            if (p.deletedMs != 0L) o.put("deletedMs", p.deletedMs)
        }

    private fun place(o: JSONObject) = PlaceEntity(
        id = o.getString("id"),
        name = o.getString("name"),
        kind = o.getString("kind"),
        lat = o.getDouble("lat"),
        lng = o.getDouble("lng"),
        radiusM = o.getInt("radiusM"),
        archived = o.getBoolean("archived"),
        createdMs = o.getLong("createdMs"),
        pauseHere = o.optBoolean("pauseHere", false),
        pauseWifi = o.optString("pauseWifi", ""),
        pauseMotionless = o.optBoolean("pauseMotionless", false),
        heartbeatMin = o.optInt("heartbeatMin", 0),
        entryDelaySec = o.optInt("entryDelaySec", -1),
        polygon = o.optString("polygon", ""),
        deletedMs = o.optLong("deletedMs", 0L),
    )

    private fun tripEditJson(e: TripEditEntity) = JSONObject()
        .put("id", e.id).put("kind", e.kind).put("atMs", e.atMs).put("otherMs", e.otherMs).put("createdMs", e.createdMs)
        .put("undoneMs", e.undoneMs)

    private fun tripEdit(o: JSONObject) = TripEditEntity(
        id = o.getString("id"),
        kind = o.getString("kind"),
        atMs = o.getLong("atMs"),
        otherMs = o.optLong("otherMs", 0L),
        createdMs = o.getLong("createdMs"),
        undoneMs = o.optLong("undoneMs", 0L),
    )

    private fun pointNoteJson(n: PointNoteEntity) = JSONObject().put("ms", n.ms).put("note", n.note).put("updatedMs", n.updatedMs)

    private fun pointNote(o: JSONObject) = PointNoteEntity(
        ms = o.getLong("ms"),
        note = o.getString("note"),
        updatedMs = o.optLong("updatedMs", 0L),
    )

    // Version 29 adds the rules (the line of what ran is not kept in a backup).
    private fun ruleJson(r: RuleEntity) = JSONObject()
        .put("id", r.id).put("name", r.name).put("enabled", r.enabled).put("trigger", r.triggerJson)
        .put("conditions", r.conditionsJson).put("actions", r.actionsJson).put("cooldownSec", r.cooldownSec)
        .put("createdMs", r.createdMs).put("lastRunMs", r.lastRunMs).put("runs", r.runs).put("sortOrder", r.sortOrder)

    private fun rule(o: JSONObject) = RuleEntity(
        id = o.getString("id"),
        name = o.getString("name"),
        enabled = o.optBoolean("enabled", true),
        triggerJson = o.getString("trigger"),
        conditionsJson = o.optString("conditions", "[]"),
        actionsJson = o.optString("actions", "[]"),
        cooldownSec = o.optInt("cooldownSec", Rule.DEFAULT_COOLDOWN_SEC),
        createdMs = o.optLong("createdMs", 0L),
        lastRunMs = o.optLong("lastRunMs", 0L),
        runs = o.optInt("runs", 0),
        sortOrder = o.optInt("sortOrder", 0),
    )

    // Version 33 adds every setting ("settings") and the offline map areas you made (each area as an object; the downloaded tiles are not kept).
    private fun mapAreaJson(a: MapAreaEntity) = JSONObject()
        .put("id", a.id).put("name", a.name).put("styleId", a.styleId).put("styleUrl", a.styleUrl)
        .put("west", a.west).put("south", a.south).put("east", a.east).put("north", a.north)
        .put("minZoom", a.minZoom).put("maxZoom", a.maxZoom).put("source", a.source).put("placeId", a.placeId)
        .put("sig", a.sig).put("createdMs", a.createdMs)

    /** An area comes back as "tiles deleted": the place and size are remembered, the map files themselves are not in a backup. */
    private fun mapArea(o: JSONObject) = MapAreaEntity(
        id = o.getString("id"),
        name = o.optString("name", ""),
        styleId = o.optString("styleId", ""),
        styleUrl = o.optString("styleUrl", ""),
        west = o.getDouble("west"),
        south = o.getDouble("south"),
        east = o.getDouble("east"),
        north = o.getDouble("north"),
        minZoom = o.optInt("minZoom", OfflineRules.AUTO_MIN_ZOOM),
        maxZoom = o.optInt("maxZoom", OfflineRules.AUTO_MAX_ZOOM),
        source = o.optString("source", ""),
        placeId = o.optString("placeId", ""),
        sig = o.optString("sig", ""),
        state = AreaState.REMOVED,
        createdMs = o.optLong("createdMs", 0L),
        doneMs = 0L,
        tiles = 0L,
        bytes = 0L,
        totalTiles = 0L,
        regionId = -1L,
        note = "",
    )

    // Version 30 adds the place goals.
    private fun placeGoalJson(g: GoalEntity) = JSONObject()
        .put("id", g.id).put("name", g.name).put("measure", g.measure).put("placeId", g.placeId).put("category", g.category)
        .put("mode", g.mode).put("period", g.period).put("days", g.days).put("direction", g.direction).put("target", g.target)
        .put("enabled", g.enabled).put("createdMs", g.createdMs).put("sortOrder", g.sortOrder)

    private fun placeGoal(o: JSONObject) = GoalEntity(
        id = o.getString("id"),
        name = o.getString("name"),
        measure = o.getString("measure"),
        placeId = o.optString("placeId", ""),
        category = o.optString("category", ""),
        mode = o.optString("mode", ""),
        period = o.optString("period", GoalPeriods.WEEK),
        days = o.optInt("days", 7),
        direction = o.optString("direction", GoalDirections.AT_LEAST),
        target = o.optDouble("target", 1.0),
        enabled = o.optBoolean("enabled", true),
        createdMs = o.optLong("createdMs", 0L),
        sortOrder = o.optInt("sortOrder", 0),
    )

    private fun mapStyleJson(m: MapStyleEntity) = JSONObject()
        .put("id", m.id).put("name", m.name).put("address", m.address).put("key", m.key)
        .put("hidden", m.hidden).put("createdMs", m.createdMs)

    private fun mapStyle(o: JSONObject) = MapStyleEntity(
        id = o.getString("id"),
        name = o.getString("name"),
        address = o.getString("address"),
        key = o.optString("key", ""),
        hidden = o.optBoolean("hidden", false),
        createdMs = o.getLong("createdMs"),
    )

    private fun profileJson(p: TrackingProfileEntity) = JSONObject()
        .put("id", p.id).put("name", p.name).put("condition", p.condition).put("conditionText", p.conditionText)
        .put("conditionNumber", p.conditionNumber).put("intervalSec", p.intervalSec).put("minMoveM", p.minMoveM)
        .put("accuracyMode", p.accuracyMode).put("priority", p.priority).put("activateDelaySec", p.activateDelaySec)
        .put("deactivateDelaySec", p.deactivateDelaySec).put("enabled", p.enabled).put("deletedAt", p.deletedAt)
        .put("createdMs", p.createdMs)

    private fun profile(o: JSONObject) = TrackingProfileEntity(
        id = o.getString("id"),
        name = o.getString("name"),
        condition = o.getString("condition"),
        conditionText = o.optString("conditionText", ""),
        conditionNumber = o.optDouble("conditionNumber", 0.0),
        intervalSec = o.getInt("intervalSec"),
        minMoveM = o.optInt("minMoveM", 0),
        accuracyMode = o.optString("accuracyMode", ""),
        priority = o.optInt("priority", 0),
        activateDelaySec = o.optInt("activateDelaySec", 0),
        deactivateDelaySec = o.optInt("deactivateDelaySec", 0),
        enabled = o.optBoolean("enabled", true),
        deletedAt = o.optLong("deletedAt", 0L),
        createdMs = o.getLong("createdMs"),
    )

    // Place visits are one short list each: [id, place, start, end, lat, lng, source, ongoing, ignored, confidence].
    // A list from before version 14 has nine values and no confidence.
    private fun visitsJson(list: List<PlaceVisitEntity>): JSONArray {
        val out = JSONArray()
        for (v in list) {
            out.put(
                JSONArray().put(v.id).put(v.placeId).put(v.startMs).put(v.endMs).put(v.lat).put(v.lng)
                    .put(v.source).put(if (v.ongoing) 1 else 0).put(if (v.ignored) 1 else 0).put(v.confidence),
            )
        }
        return out
    }

    private fun placeVisits(root: JSONObject): List<PlaceVisitEntity> {
        val array = root.optJSONArray("placeVisits") ?: return emptyList()
        return (0 until array.length()).map {
            val r = array.getJSONArray(it)
            PlaceVisitEntity(
                id = r.getString(0),
                placeId = r.getString(1),
                startMs = r.getLong(2),
                endMs = r.getLong(3),
                lat = r.getDouble(4),
                lng = r.getDouble(5),
                source = r.getString(6),
                ongoing = r.getInt(7) == 1,
                ignored = r.getInt(8) == 1,
                confidence = if (r.length() > 9) r.getInt(9) else -1,
            )
        }
    }

    // Timeline edits are one short list each: [kind, id, start, end, category, hidden, changedAt, label].
    private fun editsJson(list: List<TimelineEditEntity>): JSONArray {
        val out = JSONArray()
        for (e in list) {
            out.put(JSONArray().put(e.kind).put(e.refId).put(e.startMs).put(e.endMs).put(e.activityId).put(if (e.hidden) 1 else 0).put(e.updatedMs).put(e.label))
        }
        return out
    }

    private fun edits(root: JSONObject): List<TimelineEditEntity> {
        val array = root.optJSONArray("timelineEdits") ?: return emptyList()
        return (0 until array.length()).map {
            val r = array.getJSONArray(it)
            TimelineEditEntity(
                kind = r.getString(0),
                refId = r.getString(1),
                startMs = r.getLong(2),
                endMs = r.getLong(3),
                activityId = r.getString(4),
                hidden = r.getInt(5) == 1,
                updatedMs = r.getLong(6),
                label = r.optString(7, ""),
            )
        }
    }

    // Trips are one short list each: [id, start, end, from, to, distance, medianKmh, topKmh, activity, mode, modeSource, deletedMs] (version 31 adds the last).
    private fun tripsJson(list: List<TripEntity>): JSONArray {
        val out = JSONArray()
        for (t in list) {
            out.put(
                JSONArray().put(t.id).put(t.startMs).put(t.endMs).put(t.fromPlaceId).put(t.toPlaceId).put(t.distanceM)
                    .put(t.medianKmh).put(t.topKmh).put(t.activity).put(t.mode).put(t.modeSource).put(t.deletedMs),
            )
        }
        return out
    }

    private fun trips(root: JSONObject): List<TripEntity> {
        val array = root.optJSONArray("trips") ?: return emptyList()
        return (0 until array.length()).map {
            val r = array.getJSONArray(it)
            TripEntity(
                id = r.getString(0),
                startMs = r.getLong(1),
                endMs = r.getLong(2),
                fromPlaceId = r.getString(3),
                toPlaceId = r.getString(4),
                distanceM = r.getInt(5),
                medianKmh = r.getInt(6),
                topKmh = r.getInt(7),
                activity = r.getString(8),
                mode = r.getString(9),
                modeSource = r.getString(10),
                deletedMs = r.optLong(11, 0L),
            )
        }
    }

    // Trip readings are one short list each: [trip, time, lat, lng, accuracy].
    private fun tripPointsJson(list: List<TripPointEntity>): JSONArray {
        val out = JSONArray()
        for (p in list) out.put(JSONArray().put(p.tripId).put(p.ms).put(p.lat).put(p.lng).put(p.acc.toDouble()).put(p.steps))
        return out
    }

    private fun tripPoints(root: JSONObject): List<TripPointEntity> {
        val array = root.optJSONArray("tripPoints") ?: return emptyList()
        return (0 until array.length()).map {
            val r = array.getJSONArray(it)
            TripPointEntity(r.getString(0), r.getLong(1), r.getDouble(2), r.getDouble(3), r.getDouble(4).toFloat(), r.optLong(5, -1L))
        }
    }

    private const val DAY_MS = 86_400_000L

    /**
     * Position readings are many, so each day is one object with one short text: a reading is
     * "milliseconds after the previous one, latitude, longitude, accuracy, speed", the first one counted from the start of the
     * day and each next latitude and longitude as a change, with degrees in millionths (about 11 cm), the accuracy
     * in whole metres and the speed in centimetres per second (-1 when the phone did not say), separated by ";".
     * A version 12 file has no speed (four values) and is still read. From version 27 a reading that has any of the new values
     * (direction, altitude, battery, steps, source, profile) has eleven values: the five above, then the direction in whole degrees
     * (-1 for none), the altitude in decimetres (empty for none), the battery percent (-1), the step counter (-1), the source and
     * the profile id (commas and semicolons in those two are replaced by underscores). A reading with none of them keeps five values.
     */
    private fun rawFixesJson(list: List<RawFixEntity>): JSONArray {
        val out = JSONArray()
        for ((day, fixes) in list.sortedBy { it.ms }.groupBy { Math.floorDiv(it.ms, DAY_MS) }) {
            val sb = StringBuilder()
            var ms = day * DAY_MS
            var lat = 0L
            var lng = 0L
            for (f in fixes) {
                val la = Math.round(f.lat * 1_000_000.0)
                val lo = Math.round(f.lng * 1_000_000.0)
                if (sb.isNotEmpty()) sb.append(';')
                sb.append(f.ms - ms).append(',').append(la - lat).append(',').append(lo - lng).append(',').append(Math.round(f.acc))
                    .append(',').append(if (f.speed < 0f) -1L else Math.round(f.speed * 100.0))
                if (hasExtras(f)) {
                    sb.append(',').append(if (f.bearing < 0f) -1L else Math.round(f.bearing.toDouble()))
                        .append(',').append(f.altitude?.let { Math.round(it * 10.0).toString() } ?: "")
                        .append(',').append(f.battery).append(',').append(f.steps)
                        .append(',').append(f.source.replace(',', '_').replace(';', '_'))
                        .append(',').append(f.profileId.replace(',', '_').replace(';', '_'))
                }
                ms = f.ms
                lat = la
                lng = lo
            }
            out.put(JSONObject().put("day", day).put("rows", sb.toString()))
        }
        return out
    }

    private fun rawFixes(root: JSONObject): List<RawFixEntity> {
        val array = root.optJSONArray("rawFixes") ?: return emptyList()
        val out = ArrayList<RawFixEntity>()
        for (i in 0 until array.length()) {
            val o = array.getJSONObject(i)
            var ms = o.getLong("day") * DAY_MS
            var lat = 0L
            var lng = 0L
            val rows = o.getString("rows")
            if (rows.isEmpty()) continue
            try {
                for (row in rows.split(';')) {
                    val p = row.split(',')
                    if (p.size != 4 && p.size != 5 && p.size != 11) throw JSONException("bad reading")
                    ms += p[0].toLong()
                    lat += p[1].toLong()
                    lng += p[2].toLong()
                    val speed = if (p.size >= 5 && p[4].toLong() >= 0L) p[4].toLong() / 100f else -1f
                    if (p.size == 11) {
                        out.add(
                            RawFixEntity(
                                ms, lat / 1_000_000.0, lng / 1_000_000.0, p[3].toFloat(), speed,
                                bearing = p[5].toLong().let { if (it < 0L) -1f else it.toFloat() },
                                altitude = p[6].takeIf { it.isNotEmpty() }?.let { it.toLong() / 10.0 },
                                battery = p[7].toInt(),
                                steps = p[8].toLong(),
                                source = p[9],
                                profileId = p[10],
                            ),
                        )
                    } else {
                        out.add(RawFixEntity(ms, lat / 1_000_000.0, lng / 1_000_000.0, p[3].toFloat(), speed))
                    }
                }
            } catch (e: NumberFormatException) {
                throw JSONException("bad reading")
            }
        }
        return out
    }

    private fun hasExtras(f: RawFixEntity) =
        f.bearing >= 0f || f.altitude != null || f.battery != -1 || f.steps != -1L || f.source.isNotEmpty() || f.profileId.isNotEmpty()
}
