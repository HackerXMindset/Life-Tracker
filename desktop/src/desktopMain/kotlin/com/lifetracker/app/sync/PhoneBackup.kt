package com.lifetracker.app.sync

import androidx.room.useWriterConnection
import com.lifetracker.app.data.BackupRows
import com.lifetracker.app.data.KairosDatabase
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import org.json.JSONArray
import org.json.JSONObject

/** What opening a phone backup did here. */
data class BackupMerge(val added: Int, val changed: Int, val removed: Int, val exportedAt: String, val older: Boolean) {
    fun describe(): String = buildString {
        append("Added $added, changed $changed, removed $removed.")
        if (older) append(" This backup is older than one already opened, so it only added what was missing.")
    }
}

/**
 * One kind of row that both a backup file and the PC hold. [keys] are the fields that tell one row from another; a
 * table with none (the Timeline, whose numbers differ between devices) is told apart by everything a row says.
 */
private class Table<E>(
    val name: String,
    val sql: String,
    val keys: List<String>,
    val toJson: (E) -> JSONObject,
    val fromJson: (JSONObject) -> E,
    val all: suspend (KairosDatabase) -> List<E>,
    val put: suspend (KairosDatabase, List<E>) -> Unit,
    /** When a row is on both sides and there is nothing to compare with, the bigger of this field is kept. */
    val bigger: String? = null,
) {
    /** The row as this app would write it, so two copies of one row compare equal. */
    fun clean(o: JSONObject): JSONObject = toJson(fromJson(o))

    fun text(o: JSONObject): String =
        o.keys().asSequence().toList().filter { keys.isNotEmpty() || it != "id" }.sorted().joinToString("\u0001") { "$it=${o.get(it)}" }

    /** Rows by key. Two identical Timeline rows are two rows, so they are numbered. */
    fun byKey(rows: List<JSONObject>): LinkedHashMap<String, JSONObject> {
        val out = LinkedHashMap<String, JSONObject>()
        val seen = HashMap<String, Int>()
        for (row in rows) {
            val base = if (keys.isEmpty()) text(row) else keys.joinToString("\u0001") { row.get(it).toString() }
            val n = seen.merge(base, 1, Int::plus)!!
            out["$base\u0002$n"] = row
        }
        return out
    }

    fun rows(root: JSONObject): List<JSONObject>? = root.optJSONArray(name)?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }

    suspend fun mine(db: KairosDatabase): List<JSONObject> = all(db).map(toJson)

    suspend fun merge(db: KairosDatabase, theirs: List<JSONObject>, before: List<JSONObject>?, newer: Boolean): Triple<Int, Int, Int> {
        val mine = byKey(mine(db))
        val file = byKey(theirs.map(::clean))
        val old = before?.let { byKey(it.map(::clean)) }
        val write = ArrayList<JSONObject>()
        var added = 0
        var changed = 0
        for ((key, row) in file) {
            val here = mine[key]
            val was = old?.get(key)
            if (here == null) {
                // In the last backup but not here: deleted on this PC, so it stays deleted.
                if (was == null) {
                    write += row
                    added++
                }
            } else if (newer && text(here) != text(row)) {
                val take = when {
                    was != null -> text(here) == text(was)
                    bigger != null -> row.getDouble(bigger) > here.getDouble(bigger)
                    else -> true
                }
                if (take) {
                    write += row
                    changed++
                }
            }
        }
        // Gone from the phone and untouched here since the last backup: gone here too.
        val gone = if (!newer || old == null) emptyList() else old.filter { (key, was) ->
            key !in file && mine[key]?.let { text(it) == text(was) } == true
        }.keys.mapNotNull { mine[it] }
        if (gone.isNotEmpty()) delete(db, gone)
        if (write.isNotEmpty()) put(db, write.map(fromJson))
        return Triple(added, changed, gone.size)
    }

    private suspend fun delete(db: KairosDatabase, rows: List<JSONObject>) {
        val columns = keys.ifEmpty { listOf("id") }
        db.useWriterConnection { connection ->
            for (row in rows) {
                connection.usePrepared("DELETE FROM `$sql` WHERE ${columns.joinToString(" AND ") { "`$it` = ?" }}") { statement ->
                    columns.forEachIndexed { i, column -> statement.bindText(i + 1, row.get(column).toString()) }
                    statement.step()
                }
            }
        }
    }
}

private val TABLES: List<Table<*>> = listOf(
    Table("entries", "entries", emptyList(), BackupRows::entryJson, BackupRows::entry, { it.entryDao().all() },
        // The number is this database's own, so a new one is given.
        { db, rows -> db.entryDao().insertAll(rows.map { it.copy(id = 0) }) }),
    Table("habits", "habits", listOf("id"), BackupRows::habitJson, BackupRows::habit, { it.habitDao().allHabits() }, { db, r -> db.habitDao().upsertHabits(r) }),
    Table("completions", "habit_completions", listOf("habitId", "date"), BackupRows::completionJson, BackupRows::completion,
        { it.habitDao().allCompletions() }, { db, r -> db.habitDao().upsertCompletions(r) }, bigger = "count"),
    Table("categories", "categories", listOf("id"), BackupRows::categoryJson, BackupRows::category, { it.habitDao().allCategories() }, { db, r -> db.habitDao().upsertCategories(r) }),
    Table("todoTags", "todo_tags", listOf("id"), BackupRows::todoTagJson, BackupRows::todoTag, { it.planDao().allTodoTags() }, { db, r -> db.planDao().upsertTodoTags(r) }),
    Table("todos", "todos", listOf("id"), BackupRows::todoJson, BackupRows::todo, { it.planDao().allTodos() }, { db, r -> db.planDao().upsertTodos(r) }),
    Table("notes", "notes", listOf("id"), BackupRows::noteJson, BackupRows::note, { it.planDao().allNotes() }, { db, r -> db.planDao().upsertNotes(r) }),
    Table("meals", "meals", listOf("id"), BackupRows::mealJson, BackupRows::meal, { it.foodDao().allMeals() }, { db, r -> db.foodDao().upsertMeals(r) }),
    Table("foodGoals", "food_goals", listOf("date"), BackupRows::goalJson, BackupRows::goal, { it.foodDao().allGoals() }, { db, r -> db.foodDao().upsertGoals(r) }),
    Table("water", "water_log", listOf("date"), BackupRows::waterJson, BackupRows::waterRow, { it.foodDao().allWater() }, { db, r -> db.foodDao().upsertWater(r) }, bigger = "ml"),
    Table("foods", "foods", listOf("id"), BackupRows::foodJson, BackupRows::food, { it.foodDao().allFoods() }, { db, r -> db.foodDao().upsertFoods(r) }),
    Table("foodFavourites", "food_favourites", listOf("foodId"), BackupRows::foodFavouriteJson, BackupRows::foodFavourite, { it.foodDao().allFavourites() }, { db, r -> db.foodDao().upsertFavourites(r) }),
    Table("savedMeals", "saved_meals", listOf("id"), BackupRows::savedMealJson, BackupRows::savedMeal, { it.foodDao().allSavedMeals() }, { db, r -> db.foodDao().upsertSavedMeals(r) }),
    Table("nutrients", "nutrients", listOf("id"), BackupRows::nutrientJson, BackupRows::nutrient, { it.foodDao().allNutrients() }, { db, r -> db.foodDao().upsertNutrients(r) }),
    Table("foodNutrients", "food_nutrients", listOf("foodRef", "nutrientId"), BackupRows::foodNutrientJson, BackupRows::foodNutrient,
        { it.foodDao().allFoodNutrients() }, { db, r -> db.foodDao().upsertFoodNutrients(r) }),
    Table("supplements", "supplements", listOf("id"), BackupRows::supplementJson, BackupRows::supplement, { it.foodExtrasDao().allSupplements() }, { db, r -> db.foodExtrasDao().upsertSupplements(r) }),
    Table("supplementTaken", "supplement_taken", listOf("supplementId", "date"), BackupRows::takenJson, BackupRows::taken, { it.foodExtrasDao().allTaken() }, { db, r -> db.foodExtrasDao().upsertTaken(r) }),
    Table("weights", "weights", listOf("date"), BackupRows::weightJson, BackupRows::weight, { it.foodExtrasDao().allWeights() }, { db, r -> db.foodExtrasDao().upsertWeights(r) }),
    Table("fasts", "fasts", listOf("id"), BackupRows::fastJson, BackupRows::fast, { it.foodExtrasDao().allFasts() }, { db, r -> db.foodExtrasDao().upsertFasts(r) }),
    Table("batches", "batches", listOf("id"), BackupRows::batchJson, BackupRows::batch, { it.foodExtrasDao().allBatches() }, { db, r -> db.foodExtrasDao().upsertBatches(r) }),
    Table("mealPlans", "meal_plans", listOf("id"), BackupRows::planJson, BackupRows::plan, { it.foodExtrasDao().allPlans() }, { db, r -> db.foodExtrasDao().upsertPlans(r) }),
    Table("foodTrackers", "food_trackers", listOf("id"), BackupRows::trackerJson, BackupRows::tracker, { it.foodExtrasDao().allTrackers() }, { db, r -> db.foodExtrasDao().upsertTrackers(r) }),
    Table("trackerEvents", "tracker_events", listOf("id"), BackupRows::trackerEventJson, BackupRows::trackerEvent, { it.foodExtrasDao().allEvents() }, { db, r -> db.foodExtrasDao().upsertEvents(r) }),
    Table("moneyCategories", "money_categories", listOf("id"), BackupRows::moneyCategoryJson, BackupRows::moneyCategory, { it.moneyDao().allCategories() }, { db, r -> db.moneyDao().upsertCategories(r) }),
    Table("moneyItems", "money_items", listOf("id"), BackupRows::moneyItemJson, BackupRows::moneyItem, { it.moneyDao().allItems() }, { db, r -> db.moneyDao().upsertItems(r) }),
    Table("moneyEntries", "money_entries", listOf("id"), BackupRows::moneyEntryJson, BackupRows::moneyEntry, { it.moneyDao().allEntries() }, { db, r -> db.moneyDao().upsertEntries(r) }),
    Table("moneyAccounts", "money_accounts", listOf("id"), BackupRows::moneyAccountJson, BackupRows::moneyAccount, { it.moneyDao().allAccounts() }, { db, r -> db.moneyDao().upsertAccounts(r) }),
    Table("moneyTags", "money_tags", listOf("name"), BackupRows::moneyTagJson, BackupRows::moneyTag, { it.moneyDao().allTags() }, { db, r -> db.moneyDao().upsertTags(r) }),
    Table("moneyBudgets", "money_budgets", listOf("id"), BackupRows::moneyBudgetJson, BackupRows::moneyBudget, { it.moneyDao().allBudgets() }, { db, r -> db.moneyDao().upsertBudgets(r) }),
    Table("moneyLedgers", "money_ledgers", listOf("id"), BackupRows::moneyLedgerJson, BackupRows::moneyLedger, { it.moneyDao().allLedgers() }, { db, r -> db.moneyDao().upsertLedgers(r) }),
)

/**
 * The phone's backup file on the PC. Opening one merges it in; saving writes the last one opened with this PC's rows in
 * it, so everything the PC does not hold (places, trips, phone usage, settings) goes back to the phone as it came.
 */
class PhoneBackup(
    private val db: KairosDatabase,
    private val dir: File,
    /** Keeps what is brought in from being sent out again as this PC's own change. */
    private val habitSync: HabitFolderSync? = null,
    private val now: () -> LocalDateTime = LocalDateTime::now,
) {
    private val kept get() = File(dir, "phone-backup.json")

    private fun read(file: File): JSONObject {
        require(file.length() <= MAX_BYTES) { "That file is too large." }
        val root = runCatching { JSONObject(file.readText()) }.getOrNull()
        require(root != null && root.optString("app") == "life-tracker") { "This is not a Kairos backup." }
        require(root.optInt("version", -1) in 1..BackupRows.FORMAT_VERSION) { "This backup was made by a newer Kairos. Update the PC app first." }
        return root
    }

    /** When the backup the PC can save on top of was made, or null when there is none it can use. */
    fun baseDate(): String? {
        if (!kept.isFile) return null
        val root = runCatching { read(kept) }.getOrNull() ?: return null
        return root.optString("exportedAt").takeIf { root.optInt("version") == BackupRows.FORMAT_VERSION }
    }

    /** Merges [file] in. Nothing is changed when the file cannot be read in full. */
    suspend fun open(file: File): BackupMerge {
        val theirs = read(file)
        // Every row is read before anything is written.
        for (table in TABLES) table.rows(theirs)?.forEach { table.clean(it) }
        val before = if (kept.isFile) runCatching { read(kept) }.getOrNull() else null
        val exportedAt = theirs.optString("exportedAt")
        val older = before != null && exportedAt < before.optString("exportedAt")
        val newer = before == null || exportedAt > before.optString("exportedAt")
        copyDatabase()
        var added = 0
        var changed = 0
        var removed = 0
        suspend fun merge() {
            for (table in TABLES) {
                val rows = table.rows(theirs) ?: continue
                val (a, c, r) = table.merge(db, rows, before?.let { table.rows(it) }, newer)
                added += a
                changed += c
                removed += r
            }
        }
        if (habitSync == null) merge() else habitSync.bringingIn { merge() }
        // Rows are removed with plain SQL, which does not tell open screens on its own.
        db.invalidationTracker.refreshAsync()
        if (newer) {
            dir.mkdirs()
            val part = File(dir, "phone-backup.json.part")
            file.copyTo(part, overwrite = true)
            Files.move(part.toPath(), kept.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        return BackupMerge(added, changed, removed, exportedAt, older)
    }

    /** A whole copy of the database from just before a merge, the last few kept. */
    private suspend fun copyDatabase() {
        val copies = File(dir, "before-merge").apply { mkdirs() }
        val target = File(copies, "kairos-${now().format(STAMP)}.db")
        if (target.exists()) return
        db.useWriterConnection { connection ->
            connection.usePrepared("VACUUM INTO ?") { statement ->
                statement.bindText(1, target.absolutePath)
                statement.step()
            }
        }
        copies.listFiles().orEmpty().sortedByDescending { it.name }.drop(KEEP_COPIES).forEach { it.delete() }
    }

    /** Writes a backup into [folder] for the phone to restore, and returns the file. */
    suspend fun save(folder: File): File {
        require(baseDate() != null) { "Make a new backup on the phone and open it here first." }
        val root = read(kept)
        for (table in TABLES) {
            val old = table.rows(root)
            var rows = table.mine(db)
            if (table.keys.isEmpty()) {
                // Rows the phone knows keep its numbers; new ones get numbers after them.
                val known = table.byKey(old.orEmpty().map(table::clean))
                var next = old.orEmpty().maxOfOrNull { it.optLong("id") } ?: 0L
                rows = table.byKey(rows).map { (key, row) -> JSONObject(row.toString()).put("id", known[key]?.getLong("id") ?: ++next) }
            }
            root.put(table.name, JSONArray(rows))
        }
        val time = now()
        root.put("exportedAt", time.toString())
        // Not the phone's own naming, so its automatic tidying never counts or removes this file.
        val target = File(folder, "kairos-pc-backup-${time.format(STAMP)}.json")
        val part = File(folder, "${target.name}.part")
        part.writeText(root.toString())
        Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        return target
    }

    private companion object {
        const val MAX_BYTES = 500L * 1024 * 1024
        const val KEEP_COPIES = 3
        val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")
    }
}
