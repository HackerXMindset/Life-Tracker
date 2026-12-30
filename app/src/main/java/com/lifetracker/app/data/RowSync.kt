package com.lifetracker.app.data

import java.security.MessageDigest
import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject

/*
 * The Timeline, to-dos, food and money, both ways through the folder shared by the phone and the PC (Syncthing).
 *
 * Each device writes only its own file, holding every row it has and every row it knows was deleted, each with the time
 * of its last change. Reading the other device's file, the newer change to a row wins. Habits, their ticks, categories
 * and notes are not here: they travel in the Streak files.
 */

/** What the phone and the PC each do their own way. */
interface RowStore {
    /** Runs [block] as one change to the database: all of it or none, with nothing else written in the middle. */
    suspend fun inTransaction(block: suspend () -> Unit)

    /** Deletes the one row of [table] that has the same key fields as [row]. */
    suspend fun delete(table: SyncTable<*>, row: JSONObject)
}

/** Why the rows here are being looked at, which decides what a difference since the last look means. */
enum class RowLook {
    /** What differs was changed on this device. */
    NORMAL,

    /** Rows were just brought in from a phone backup: not this device's own change. */
    BACKUP,

    /** A backup was just restored: what came back is a change, but what is missing is not a deletion. */
    RESTORE,
}

/** When a row last changed, what it said then ([hash] is null once deleted), and for the Timeline its number here. */
class RowMark(var time: Long, var hash: String?, var id: Long = 0)

/** What the sync remembers between runs. Losing it is safe: nothing is then taken to be deleted. */
class RowMemory(var device: String = "") {
    val tables = LinkedHashMap<String, LinkedHashMap<String, RowMark>>()

    /** Describes the last file written, so the same one is not written again. */
    var sent = ""

    /** The last file taken in from each other device. */
    val read = LinkedHashMap<String, String>()

    fun toText(): String {
        val t = JSONObject()
        for ((name, marks) in tables) {
            val o = JSONObject()
            for ((key, m) in marks) o.put(key, JSONArray().put(m.time).put(m.hash ?: "").put(m.id))
            t.put(name, o)
        }
        val r = JSONObject()
        read.forEach { (device, file) -> r.put(device, file) }
        return JSONObject().put("device", device).put("sent", sent).put("read", r).put("tables", t).toString()
    }

    companion object {
        fun parse(text: String?): RowMemory {
            if (text == null) return RowMemory()
            return runCatching {
                val root = JSONObject(text)
                val memory = RowMemory(root.getString("device"))
                memory.sent = root.optString("sent")
                root.optJSONObject("read")?.let { r -> r.keys().asSequence().toList().forEach { memory.read[it] = r.getString(it) } }
                val t = root.getJSONObject("tables")
                for (name in t.keys().asSequence().toList()) {
                    val o = t.getJSONObject(name)
                    val marks = LinkedHashMap<String, RowMark>()
                    for (key in o.keys().asSequence().toList()) {
                        val a = o.getJSONArray(key)
                        marks[key] = RowMark(a.getLong(0), a.getString(1).ifEmpty { null }, a.getLong(2))
                    }
                    memory.tables[name] = marks
                }
                memory
            }.getOrDefault(RowMemory())
        }
    }
}

data class RowResult(var added: Int = 0, var changed: Int = 0, var removed: Int = 0, var skipped: Int = 0)

/** [text] is the file to write, or null when the last one already says all of this. */
class RowRun(val result: RowResult, val text: String?, val digest: String)

class RowSync(
    private val db: AppDatabase,
    private val store: RowStore,
    private val phone: Boolean,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val tables = SyncTables.all.filter { it.name !in SyncTables.inStreakFiles }

    private class Row(val json: JSONObject, var id: Long, val hash: String)

    /** Notices what differs here since the last look and stamps it in [memory]. */
    suspend fun look(memory: RowMemory, mode: RowLook = RowLook.NORMAL) {
        store.inTransaction { for (table in tables) read(table, memory, mode) }
    }

    /**
     * Takes in [others], the files of other devices, and says what this one should now write. [memory] is changed; keep
     * it only when this returns. With [again] the file is given even when it says nothing new.
     */
    suspend fun run(memory: RowMemory, others: List<JSONObject>, again: Boolean = false): RowRun {
        val result = RowResult()
        val out = JSONObject()
        val said = StringBuilder()
        store.inTransaction {
            for (table in tables) {
                val local = read(table, memory, RowLook.NORMAL)
                val marks = memory.tables.getValue(table.name)
                for (file in others) apply(table, file, local, marks, result)
                val rows = JSONArray()
                for ((key, mark) in marks) {
                    said.append(table.name).append('|').append(key).append('|').append(mark.time).append('|').append(mark.hash).append('\n')
                    val item = JSONObject().put("k", key).put("t", mark.time)
                    if (mark.hash != null) item.put("r", local[key]?.json ?: continue)
                    rows.put(item)
                }
                out.put(table.name, rows)
            }
        }
        val digest = sha(said.toString())
        val text = if (digest == memory.sent && !again) null else JSONObject()
            .put("app", APP).put("format", FORMAT).put("device", memory.device).put("phone", phone).put("tables", out).toString()
        return RowRun(result, text, digest)
    }

    // ---- what is here ----

    private suspend fun read(table: SyncTable<*>, memory: RowMemory, mode: RowLook): LinkedHashMap<String, Row> {
        val first = table.name !in memory.tables
        val marks = memory.tables.getOrPut(table.name) { LinkedHashMap() }
        val timeline = table.keys.isEmpty()
        val rows = table.read(db).map { Row(it, if (timeline) it.getLong("id") else 0L, hash(it, timeline)) }
        val local = if (timeline) number(rows, marks, mode) else rows.associateByTo(LinkedHashMap()) { table.keyOf(it.json) }

        val time = now()
        for ((key, row) in local) {
            val mark = marks[key]
            when {
                // The first time, everything is stamped as old as can be: sent, but never over another device's copy.
                mark == null -> marks[key] = RowMark(if (first || mode == RowLook.BACKUP) OLDEST else time, row.hash, row.id)
                mark.hash != row.hash -> {
                    mark.time = if (mode == RowLook.BACKUP && mark.hash != null) OLDEST else maxOf(time, mark.time + 1)
                    mark.hash = row.hash
                    mark.id = row.id
                }
                else -> mark.id = row.id
            }
        }
        for (key in marks.filter { it.value.hash != null && it.key !in local }.keys.toList()) {
            val mark = marks.getValue(key)
            if (mode == RowLook.NORMAL) {
                mark.time = maxOf(time, mark.time + 1)
                mark.hash = null
            } else {
                marks.remove(key)
            }
        }
        return local
    }

    /**
     * Gives each Timeline row the name it travels under. A row keeps its name when its words or its number are the same
     * as last time; a new one is named after its words, so both devices name the same old entry the same way.
     */
    private fun number(rows: List<Row>, marks: Map<String, RowMark>, mode: RowLook): LinkedHashMap<String, Row> {
        val live = marks.filterValues { it.hash != null }
        val names = HashMap<Row, String>()
        val used = HashSet<String>()
        fun claim(row: Row, key: String) {
            names[row] = key
            used += key
        }
        val byId = live.entries.associate { it.value.id to it.key }
        for (row in rows) byId[row.id]?.takeIf { it !in used && live.getValue(it).hash == row.hash }?.let { claim(row, it) }
        // A restored backup can give the same entry another number.
        val byHash = live.entries.groupBy({ it.value.hash }, { it.key })
        for (row in rows) if (row !in names) byHash[row.hash]?.firstOrNull { it !in used }?.let { claim(row, it) }
        // Same number, other words: edited. After a restore a number says nothing.
        if (mode != RowLook.RESTORE) {
            for (row in rows) if (row !in names) byId[row.id]?.takeIf { it !in used }?.let { claim(row, it) }
        }
        for (row in rows) {
            if (row in names) continue
            var n = 1
            while ("${row.hash}#$n" in used || "${row.hash}#$n" in live) n++
            claim(row, "${row.hash}#$n")
        }
        return rows.associateByTo(LinkedHashMap()) { names.getValue(it) }
    }

    // ---- what another device says ----

    private suspend fun apply(
        table: SyncTable<*>,
        file: JSONObject,
        local: LinkedHashMap<String, Row>,
        marks: LinkedHashMap<String, RowMark>,
        result: RowResult,
    ) {
        val array = file.optJSONObject("tables")?.optJSONArray(table.name) ?: return
        val items = (0 until array.length()).mapNotNull { array.optJSONObject(it) }
        val theirNames = items.mapTo(HashSet()) { it.optString("k") }
        val theirPhone = file.optBoolean("phone")
        val timeline = table.keys.isEmpty()
        for (item in items) {
            val key = item.optString("k")
            val time = item.optLong("t")
            if (key.isEmpty() || time <= 0L) continue
            val mark = marks[key]
            val json = item.optJSONObject("r")
            if (json == null) {
                if (mark != null && time <= mark.time) continue
                val gone = local.remove(key)
                if (gone != null) {
                    remove(table, gone)
                    result.removed++
                }
                marks[key] = RowMark(time, null)
                continue
            }
            val row = runCatching { table.clean(json) }.getOrNull()
            if (row == null || (!timeline && table.keyOf(row) != key)) {
                result.skipped++
                continue
            }
            val hash = hash(row, timeline)
            if (timeline && mark == null) {
                // The same entry both already had, under two names: both settle on the lower one, and nothing is added.
                val twin = local.entries.firstOrNull { it.value.hash == hash && it.key !in theirNames }
                if (twin != null) {
                    if (key < twin.key) {
                        val name = twin.key
                        val mine = twin.value
                        val old = marks.remove(name)
                        local.remove(name)
                        local[key] = mine
                        marks[key] = RowMark(maxOf(time, old?.time ?: 0L), hash, mine.id)
                    }
                    continue
                }
            }
            val mine = local[key]
            if (mark != null && mark.hash == hash) {
                mark.time = maxOf(mark.time, time)
                continue
            }
            if (mark != null && !wins(time, row, hash, theirPhone, mark, mine)) continue
            val id = put(table, row, mine?.id)
            if (mine == null) result.added++ else result.changed++
            local[key] = Row(row, id, hash)
            marks[key] = RowMark(time, hash, id)
        }
    }

    /** Whether their different version of a row replaces this one. */
    private fun wins(time: Long, row: JSONObject, hash: String, theirPhone: Boolean, mark: RowMark, mine: Row?): Boolean {
        if (time != mark.time) return time > mark.time
        if (mine == null) return false
        // Same age: the version that says more (a newer Kairos knows more fields), then the phone's.
        val theirs = filled(row)
        val ours = filled(mine.json)
        if (theirs != ours) return theirs > ours
        if (theirPhone != phone) return theirPhone
        return hash > mine.hash
    }

    private fun filled(row: JSONObject): Int = row.keys().asSequence().toList().count { !row.isNull(it) }

    /** Writes [row], over the Timeline entry numbered [id] when there is one, and returns its number. */
    private suspend fun put(table: SyncTable<*>, row: JSONObject, id: Long?): Long {
        if (table.keys.isNotEmpty()) {
            table.write(db, listOf(row))
            return 0L
        }
        val entry = BackupRows.entry(row)
        if (id == null) return db.entryDao().insert(entry.copy(id = 0))
        db.entryDao().update(entry.copy(id = id))
        return id
    }

    private suspend fun remove(table: SyncTable<*>, row: Row) {
        if (table.keys.isEmpty()) db.entryDao().deleteById(row.id) else store.delete(table, row.json)
    }

    private fun hash(row: JSONObject, timeline: Boolean): String = sha(canonical(row, if (timeline) "id" else null))

    /** The same words for the same row on Android and on Windows, whose JSON libraries order and print differently. */
    private fun canonical(value: Any?, skip: String? = null): String = when (value) {
        is JSONObject -> value.keys().asSequence().toList().sorted().filter { it != skip && !value.isNull(it) }
            .joinToString(",", "{", "}") { "$it:${canonical(value.get(it))}" }
        is JSONArray -> (0 until value.length()).joinToString(",", "[", "]") { canonical(value.opt(it)) }
        is Int, is Long -> value.toString()
        is Number -> value.toDouble().let { if (it % 1.0 == 0.0 && abs(it) < 1e15) it.toLong().toString() else it.toString() }
        is String -> "${value.length}:$value"
        else -> value.toString()
    }

    private fun sha(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    companion object {
        const val APP = "kairos-rows"
        const val FORMAT = 1
        private const val OLDEST = 1L

        /** How many of a device's own files stay in the folder. */
        const val KEEP = 2
        const val MAX_BYTES = 100L * 1024 * 1024

        /** Not `.json`, so Streak and the backup lists leave these alone. */
        fun fileName(stamp: String, device: String): String = "kairos-rows_${stamp}_$device.kairos"

        /** Which device wrote [name], or null when it is not one of these files. */
        fun deviceOf(name: String): String? =
            if (!name.startsWith("kairos-rows_") || !name.endsWith(".kairos") || name.contains("sync-conflict")) null
            else name.removeSuffix(".kairos").substringAfterLast('_')

        /** The newest file of each device other than [own]. */
        fun newestOfOthers(names: List<String>, own: String): List<String> =
            names.mapNotNull { n -> deviceOf(n)?.takeIf { it != own }?.let { it to n } }
                .groupBy({ it.first }, { it.second })
                .map { (_, files) -> files.max() }

        /** Reads another device's file, or null when it is not one this version understands. */
        fun parse(text: String): JSONObject? =
            runCatching { JSONObject(text) }.getOrNull()?.takeIf { it.optString("app") == APP && it.optInt("format") == FORMAT }
    }
}
