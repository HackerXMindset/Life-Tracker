package com.lifetracker.app.sync

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import com.lifetracker.app.data.KairosDatabase
import com.lifetracker.app.data.RowLook
import com.lifetracker.app.data.RowMemory
import com.lifetracker.app.data.RowResult
import com.lifetracker.app.data.RowStore
import com.lifetracker.app.data.RowSync
import com.lifetracker.app.data.SyncTable
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/** What one look at the folder did to the Timeline, to-dos, food and money. */
data class RowReport(val rows: RowResult, val wrote: Boolean, val unreadable: List<String>) {
    fun describe(): String = buildString {
        if (rows.added + rows.changed + rows.removed > 0) append("Timeline, food and money: added ${rows.added}, changed ${rows.changed}, removed ${rows.removed}.")
        if (rows.skipped > 0) append(" Left out ${rows.skipped} rows that could not be read; update Kairos on both.")
        if (unreadable.isNotEmpty()) append(" Could not read ${unreadable.joinToString()}.")
    }.trim()
}

/** [RowSync] for the PC: the files in the shared folder and the PC's database. */
class RowFolderSync(
    private val db: KairosDatabase,
    private val dir: File,
    private val now: () -> LocalDateTime = LocalDateTime::now,
    millis: () -> Long = System::currentTimeMillis,
    /** True only in tests that stand in for the phone. */
    phone: Boolean = false,
) {
    private val lock = Mutex()
    private val kept get() = File(dir, "sync-rows.json")

    private val store = object : RowStore {
        override suspend fun inTransaction(block: suspend () -> Unit) {
            db.useWriterConnection { connection -> connection.immediateTransaction { block() } }
            db.invalidationTracker.refreshAsync()
        }

        override suspend fun delete(table: SyncTable<*>, row: JSONObject) {
            db.useWriterConnection { connection ->
                connection.usePrepared("DELETE FROM `${table.sql}` WHERE ${table.keys.joinToString(" AND ") { "`$it` = ?" }}") { statement ->
                    table.keys.forEachIndexed { i, column -> statement.bindText(i + 1, row.get(column).toString()) }
                    statement.step()
                }
            }
        }
    }
    private val engine = RowSync(db, store, phone, millis)

    private fun load(): RowMemory =
        RowMemory.parse(if (kept.isFile) kept.readText() else null).also {
            if (it.device.isEmpty()) it.device = UUID.randomUUID().toString().take(8)
        }

    private fun save(memory: RowMemory) {
        dir.mkdirs()
        val part = File(dir, "sync-rows.json.part")
        part.writeText(memory.toText())
        Files.move(part.toPath(), kept.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    suspend fun sync(folder: File): RowReport = lock.withLock {
        require(folder.isDirectory) { "The folder is missing." }
        val memory = load()
        val files = folder.listFiles().orEmpty().filter { it.isFile }.associateBy { it.name }
        val others = ArrayList<JSONObject>()
        val taken = LinkedHashMap<String, String>()
        val unreadable = ArrayList<String>()
        for (name in RowSync.newestOfOthers(files.keys.toList(), memory.device)) {
            val file = files.getValue(name)
            val device = RowSync.deviceOf(name)!!
            val stamp = "$name ${file.length()}"
            if (memory.read[device] == stamp) continue
            val root = if (file.length() > RowSync.MAX_BYTES) null else RowSync.parse(file.readText())
            if (root == null) unreadable += name else {
                others += root
                taken[device] = stamp
            }
        }
        if (others.isNotEmpty()) copyDatabase()
        val own = { folder.listFiles().orEmpty().filter { it.isFile && RowSync.deviceOf(it.name) == memory.device } }
        val run = engine.run(memory, others, again = own().isEmpty())
        memory.read.putAll(taken)
        // What was taken in is remembered before the file goes out, so a failed write is only tried again.
        save(memory)
        val text = run.text
        if (text != null) {
            val name = RowSync.fileName(now().format(STAMP), memory.device)
            val part = File(folder, "$name.part")
            part.writeText(text)
            Files.move(part.toPath(), File(folder, name).toPath(), StandardCopyOption.REPLACE_EXISTING)
            own().sortedByDescending { it.name }.drop(RowSync.KEEP).forEach { it.delete() }
            memory.sent = run.digest
            save(memory)
        }
        RowReport(run.result, text != null, unreadable)
    }

    /**
     * Runs [block], which brings in another device's rows (a backup). What was changed here before it is stamped as this
     * PC's; what it brings is not.
     */
    suspend fun <T> bringingIn(block: suspend () -> T): T = lock.withLock {
        if (!kept.isFile) return@withLock block()
        val memory = load()
        engine.look(memory)
        save(memory)
        val result = block()
        engine.look(memory, RowLook.BACKUP)
        save(memory)
        result
    }

    /** A whole copy of the database from before the day's first change from another device, the last few days kept. */
    private suspend fun copyDatabase() {
        val copies = File(dir, "before-sync").apply { mkdirs() }
        val target = File(copies, "kairos-${LocalDate.from(now())}.db")
        if (target.exists()) return
        db.useWriterConnection { connection ->
            connection.usePrepared("VACUUM INTO ?") { statement ->
                statement.bindText(1, target.absolutePath)
                statement.step()
            }
        }
        copies.listFiles().orEmpty().sortedByDescending { it.name }.drop(KEEP_COPIES).forEach { it.delete() }
    }

    private companion object {
        const val KEEP_COPIES = 3
        val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS")
    }
}
