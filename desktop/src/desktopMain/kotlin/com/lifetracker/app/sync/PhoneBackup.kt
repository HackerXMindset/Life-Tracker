package com.lifetracker.app.sync

import androidx.room.useWriterConnection
import com.lifetracker.app.data.BackupRows
import com.lifetracker.app.data.KairosDatabase
import com.lifetracker.app.data.SyncTable
import com.lifetracker.app.data.SyncTables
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

private fun <E> SyncTable<E>.text(o: JSONObject): String =
    o.keys().asSequence().toList().filter { keys.isNotEmpty() || it != "id" }.sorted().joinToString("\u0001") { "$it=${o.get(it)}" }

/** Rows by key. Two identical Timeline rows are two rows, so they are numbered. */
private fun <E> SyncTable<E>.byKey(rows: List<JSONObject>): LinkedHashMap<String, JSONObject> {
    val out = LinkedHashMap<String, JSONObject>()
    val seen = HashMap<String, Int>()
    for (row in rows) {
        val base = if (keys.isEmpty()) text(row) else keyOf(row)
        val n = seen.merge(base, 1, Int::plus)!!
        out["$base\u0002$n"] = row
    }
    return out
}

private fun <E> SyncTable<E>.rows(root: JSONObject): List<JSONObject>? =
    root.optJSONArray(name)?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }

private suspend fun <E> SyncTable<E>.merge(db: KairosDatabase, theirs: List<JSONObject>, before: List<JSONObject>?, newer: Boolean): Triple<Int, Int, Int> {
    val mine = byKey(read(db))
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
    if (write.isNotEmpty()) write(db, write)
    return Triple(added, changed, gone.size)
}

private suspend fun <E> SyncTable<E>.delete(db: KairosDatabase, rows: List<JSONObject>) {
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

/**
 * The phone's backup file on the PC. Opening one merges it in; saving writes the last one opened with this PC's rows in
 * it, so everything the PC does not hold (places, trips, phone usage, settings) goes back to the phone as it came.
 */
class PhoneBackup(
    private val db: KairosDatabase,
    private val dir: File,
    /** Keeps what is brought in from being sent out again as this PC's own change. */
    private val habitSync: HabitFolderSync? = null,
    private val rowSync: RowFolderSync? = null,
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
        for (table in SyncTables.all) table.rows(theirs)?.forEach { table.clean(it) }
        val before = if (kept.isFile) runCatching { read(kept) }.getOrNull() else null
        val exportedAt = theirs.optString("exportedAt")
        val older = before != null && exportedAt < before.optString("exportedAt")
        val newer = before == null || exportedAt > before.optString("exportedAt")
        copyDatabase()
        var added = 0
        var changed = 0
        var removed = 0
        suspend fun merge() {
            for (table in SyncTables.all) {
                val rows = table.rows(theirs) ?: continue
                // What the PC cannot delete is not "deleted here" when it is missing.
                val last = before?.takeIf { table.name !in SyncTables.phoneOnlyEdits }?.let { table.rows(it) }
                val (a, c, r) = table.merge(db, rows, last, newer)
                added += a
                changed += c
                removed += r
            }
        }
        suspend fun habits() = if (habitSync == null) merge() else habitSync.bringingIn { merge() }
        if (rowSync == null) habits() else rowSync.bringingIn { habits() }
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
        for (table in SyncTables.all) {
            val old = table.rows(root)
            var rows = table.read(db)
            if (table.keys.isEmpty()) {
                // Rows the phone knows keep its numbers; new ones get numbers after them.
                val known = table.byKey(old.orEmpty().map(table::clean))
                var next = old.orEmpty().maxOfOrNull { it.optLong("id") } ?: 0L
                rows = table.byKey(rows).map { (key, row) -> JSONObject(row.toString()).put("id", known[key]?.getLong("id") ?: ++next) }
            }
            // The phone replaces all its activities with what the file says, so none it had may be left out.
            if (table.name in SyncTables.phoneOnlyEdits) {
                rows = (table.byKey(old.orEmpty().map(table::clean)) + table.byKey(rows)).values.toList()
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
