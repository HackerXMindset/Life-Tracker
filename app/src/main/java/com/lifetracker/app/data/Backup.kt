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
    const val FORMAT_VERSION = BackupRows.FORMAT_VERSION

    fun encode(data: BackupData): String =
        JSONObject()
            .put("app", APP_NAME)
            .put("version", FORMAT_VERSION)
            .put("exportedAt", data.exportedAt)
            .put("entries", array(data.entries, BackupRows::entryJson))
            .put("habits", array(data.habits, BackupRows::habitJson))
            .put("completions", array(data.completions, BackupRows::completionJson))
            .put("categories", array(data.categories, BackupRows::categoryJson))
            .put("todoTags", array(data.todoTags, BackupRows::todoTagJson))
            .put("todos", array(data.todos, BackupRows::todoJson))
            .put("notes", array(data.notes, BackupRows::noteJson))
            .put("imported", array(data.imported, ::importedJson))
            .put("meals", array(data.meals, BackupRows::mealJson))
            .put("foodGoals", array(data.foodGoals, BackupRows::goalJson))
            .put("water", array(data.water, BackupRows::waterJson))
            .put("activityTypes", array(data.activityTypes, ::activityJson))
            .put("moneyCategories", array(data.moneyCategories, BackupRows::moneyCategoryJson))
            .put("moneyItems", array(data.moneyItems, BackupRows::moneyItemJson))
            .put("moneyEntries", array(data.moneyEntries, BackupRows::moneyEntryJson))
            .put("moneyAccounts", array(data.moneyAccounts, BackupRows::moneyAccountJson))
            .put("moneyTags", array(data.moneyTags, BackupRows::moneyTagJson))
            .put("moneyBudgets", array(data.moneyBudgets, BackupRows::moneyBudgetJson))
            .put("moneyLedgers", array(data.moneyLedgers, BackupRows::moneyLedgerJson))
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
            .put("foods", array(data.foods, BackupRows::foodJson))
            .put("foodFavourites", array(data.foodFavourites, BackupRows::foodFavouriteJson))
            .put("savedMeals", array(data.savedMeals, BackupRows::savedMealJson))
            .put("nutrients", array(data.nutrients, BackupRows::nutrientJson))
            .put("foodNutrients", array(data.foodNutrients, BackupRows::foodNutrientJson))
            .put("supplements", array(data.supplements, BackupRows::supplementJson))
            .put("supplementTaken", array(data.supplementTaken, BackupRows::takenJson))
            .put("weights", array(data.weights, BackupRows::weightJson))
            .put("fasts", array(data.fasts, BackupRows::fastJson))
            .put("batches", array(data.batches, BackupRows::batchJson))
            .put("mealPlans", array(data.mealPlans, BackupRows::planJson))
            .put("foodTrackers", array(data.foodTrackers, BackupRows::trackerJson))
            .put("trackerEvents", array(data.trackerEvents, BackupRows::trackerEventJson))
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
                entries = list(root, "entries", required = true, BackupRows::entry),
                habits = list(root, "habits", required = false, BackupRows::habit),
                completions = list(root, "completions", required = false, BackupRows::completion),
                categories = list(root, "categories", required = false, BackupRows::category),
                todoTags = list(root, "todoTags", required = false, BackupRows::todoTag),
                todos = list(root, "todos", required = false, BackupRows::todo),
                notes = list(root, "notes", required = false, BackupRows::note),
                imported = list(root, "imported", required = false, ::imported),
                meals = list(root, "meals", required = false, BackupRows::meal),
                foodGoals = list(root, "foodGoals", required = false, BackupRows::goal),
                water = list(root, "water", required = false, BackupRows::waterRow),
                activityTypes = list(root, "activityTypes", required = false, ::activity),
                moneyCategories = list(root, "moneyCategories", required = false, BackupRows::moneyCategory),
                moneyItems = list(root, "moneyItems", required = false, BackupRows::moneyItem),
                moneyEntries = list(root, "moneyEntries", required = false, BackupRows::moneyEntry),
                moneyAccounts = list(root, "moneyAccounts", required = false, BackupRows::moneyAccount),
                moneyTags = list(root, "moneyTags", required = false, BackupRows::moneyTag),
                moneyBudgets = list(root, "moneyBudgets", required = false, BackupRows::moneyBudget),
                moneyLedgers = list(root, "moneyLedgers", required = false, BackupRows::moneyLedger),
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
                foods = list(root, "foods", required = false, BackupRows::food),
                foodFavourites = list(root, "foodFavourites", required = false, BackupRows::foodFavourite),
                savedMeals = list(root, "savedMeals", required = false, BackupRows::savedMeal),
                nutrients = list(root, "nutrients", required = false, BackupRows::nutrient),
                foodNutrients = list(root, "foodNutrients", required = false, BackupRows::foodNutrient),
                supplements = list(root, "supplements", required = false, BackupRows::supplement),
                supplementTaken = list(root, "supplementTaken", required = false, BackupRows::taken),
                weights = list(root, "weights", required = false, BackupRows::weight),
                fasts = list(root, "fasts", required = false, BackupRows::fast),
                batches = list(root, "batches", required = false, BackupRows::batch),
                mealPlans = list(root, "mealPlans", required = false, BackupRows::plan),
                foodTrackers = list(root, "foodTrackers", required = false, BackupRows::tracker),
                trackerEvents = list(root, "trackerEvents", required = false, BackupRows::trackerEvent),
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

    private fun importedJson(i: ImportedItemEntity) = JSONObject()
        .put("source", i.source).put("sourceId", i.sourceId).put("entryId", i.entryId)

    private fun imported(o: JSONObject) = ImportedItemEntity(
        source = o.getString("source"),
        sourceId = o.getString("sourceId"),
        entryId = o.getLong("entryId"),
    )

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
