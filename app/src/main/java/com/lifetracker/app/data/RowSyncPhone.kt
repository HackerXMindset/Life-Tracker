package com.lifetracker.app.data

import android.content.Context
import androidx.documentfile.provider.DocumentFile
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lifetracker.app.data.streak.StreakFolderWriter
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** [RowSync] for the phone: the files in the shared folder (the same one the Streak files go to) and the phone's database. */
object RowSyncPhone {
    private val lock = Mutex()
    private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS")

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("row_sync", Context.MODE_PRIVATE)

    /** Off until you switch it on. */
    fun isOn(context: Context): Boolean = prefs(context).getBoolean("on", false)

    fun setOn(context: Context, on: Boolean) = prefs(context).edit().putBoolean("on", on).apply()

    /** What the last look did, for the settings page. */
    fun lastNote(context: Context): String? = prefs(context).getString("note", null)

    private fun note(context: Context, text: String): String {
        val time = LocalDateTime.now().toString().take(16).replace('T', ' ')
        prefs(context).edit().putString("note", "$time: $text").apply()
        return text
    }

    private fun memoryFile(context: Context) = File(context.applicationContext.filesDir, "sync-rows.json")

    private fun load(context: Context): RowMemory {
        val file = memoryFile(context)
        return RowMemory.parse(if (file.isFile) file.readText() else null).also {
            if (it.device.isEmpty()) it.device = UUID.randomUUID().toString().take(8)
        }
    }

    private fun save(context: Context, memory: RowMemory) {
        val file = memoryFile(context)
        val part = File(file.parentFile, "${file.name}.part")
        part.writeText(memory.toText())
        if (!part.renameTo(file)) throw IOException("Could not save what was synced.")
    }

    private fun engine(context: Context): RowSync {
        val db = AppDatabase.get(context)
        val store = object : RowStore {
            override suspend fun inTransaction(block: suspend () -> Unit) {
                db.withTransaction { block() }
            }

            override suspend fun delete(table: SyncTable<*>, row: JSONObject) {
                db.openHelper.writableDatabase.execSQL(
                    "DELETE FROM `${table.sql}` WHERE ${table.keys.joinToString(" AND ") { "`$it` = ?" }}",
                    table.keys.map { row.get(it).toString() }.toTypedArray<Any>(),
                )
            }
        }
        return RowSync(db, store, phone = true)
    }

    /** Takes in the PC's changes and writes this phone's. Returns what happened, in words. */
    suspend fun run(context: Context): String = withContext(Dispatchers.IO) {
        if (!isOn(context)) return@withContext "PC sync is off."
        lock.withLock {
            try {
                note(context, sync(context))
            } catch (e: Exception) {
                AppLog.e("PcSync", "Could not sync with the PC", e)
                note(context, "Not synced: ${e.message ?: "something went wrong"}")
            }
        }
    }

    private suspend fun sync(context: Context): String {
        val uri = DataSources(context).folder(DataSources.Slot.Streak) ?: return "Choose the shared folder first."
        if (!StreakFolderWriter.canWrite(context)) return "The shared folder can only be read. Choose it again to allow writing."
        val dir = DocumentFile.fromTreeUri(context, uri)?.takeIf { it.exists() && it.canWrite() }
            ?: return "The shared folder is missing or cannot be written to."

        val memory = load(context)
        val files = dir.listFiles().filter { it.isFile }.mapNotNull { f -> f.name?.let { it to f } }.toMap()
        val others = ArrayList<JSONObject>()
        val taken = LinkedHashMap<String, String>()
        var unreadable = 0
        for (name in RowSync.newestOfOthers(files.keys.toList(), memory.device)) {
            val file = files.getValue(name)
            val device = RowSync.deviceOf(name)!!
            val stamp = "$name ${file.length()}"
            if (memory.read[device] == stamp) continue
            val text = if (file.length() > RowSync.MAX_BYTES) {
                null
            } else {
                context.contentResolver.openInputStream(file.uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            }
            val root = text?.let { RowSync.parse(it) }
            if (root == null) unreadable++ else {
                others += root
                taken[device] = stamp
            }
        }
        if (others.isNotEmpty()) BackupManager.copyBeforeSync(context)

        fun own() = dir.listFiles().filter { f -> f.isFile && f.name?.let { RowSync.deviceOf(it) == memory.device } == true }
        val run = engine(context).run(memory, others, again = own().isEmpty())
        memory.read.putAll(taken)
        // What was taken in is remembered before the file goes out, so a failed write is only tried again.
        save(context, memory)
        val text = run.text
        if (text != null) {
            write(context, dir, RowSync.fileName(LocalDateTime.now().format(STAMP), memory.device), text)
            own().sortedByDescending { it.name }.drop(RowSync.KEEP).forEach { runCatching { it.delete() } }
            memory.sent = run.digest
            save(context, memory)
        }

        // What each device recorded by itself only goes one way. Trouble with it does not undo the rest.
        val days = try {
            PhoneDaysSync.send(context, dir) { name, text -> write(context, dir, name, text) }
            val unread = PhoneDaysSync.receive(context, dir)
            if (unread.isEmpty()) null else " Could not read ${unread.joinToString()}."
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.e("PcSync", "Could not exchange the recorded Timeline", e)
            " The recorded Timeline was not exchanged: ${e.message ?: "something went wrong"}"
        }

        val settings = try {
            settings(context, dir, memory.device)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.e("PcSync", "Could not exchange settings", e)
            " Settings were not exchanged."
        }

        val r = run.result
        return buildString {
            append(
                when {
                    r.added + r.changed + r.removed > 0 -> "From the PC: added ${r.added}, changed ${r.changed}, removed ${r.removed}."
                    text != null -> "Sent your changes."
                    else -> "Up to date."
                },
            )
            if (r.skipped > 0) append(" Left out ${r.skipped} rows that could not be read; update Kairos on both.")
            if (unreadable > 0) append(" Could not read $unreadable file(s).")
            days?.let { append(it) }
            settings?.let { append(it) }
        }
    }

    /** The few settings both apps share: the newer change to each wins. */
    private fun settings(context: Context, dir: DocumentFile, device: String): String? {
        val money = MoneySettings(context)
        val current = mapOf(
            SharedSettings.WATER to SharedSettings.water(FoodSettings.waterGoalMl(context), FoodSettings.glassMl(context)),
            SharedSettings.WEIGHT_GOAL to SharedSettings.decimal(FoodSettings.weightGoalKg(context)),
            SharedSettings.FAST to SharedSettings.fast(FoodSettings.fastStartMs(context), FoodSettings.fastGoalHours(context)),
            SharedSettings.CURRENCY to money.currency,
            SharedSettings.MONEY_START to SharedSettings.decimal(money.startingBalance),
            SharedSettings.MONTH_DAY to money.monthStartDay.toString(),
            SharedSettings.MAIN_BOOK to money.mainLedgerName,
        )
        val files = dir.listFiles().filter { it.isFile }.mapNotNull { f -> f.name?.let { it to f } }.toMap()
        val others = SettingsSync.newestOfOthers(files.keys.toList(), device).mapNotNull { name ->
            val file = files.getValue(name)
            if (file.length() > SettingsSync.MAX_BYTES) null
            else context.contentResolver.openInputStream(file.uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
        }
        val own = files.filterKeys { SettingsSync.deviceOf(it) == device }
        val sync = SettingsSync(File(context.applicationContext.filesDir, "sync-settings.json"), phone = true)
        val run = sync.run(current, others, device, again = own.isEmpty())
        for ((key, value) in run.apply) when (key) {
            SharedSettings.WATER -> SharedSettings.pair(value)?.let { FoodSettings.setWater(context, it.first.toInt(), it.second.toInt()) }
            SharedSettings.WEIGHT_GOAL -> value.toDoubleOrNull()?.let { FoodSettings.setWeightGoal(context, it) }
            SharedSettings.FAST -> SharedSettings.pair(value)?.let { FoodSettings.setFast(context, it.first, it.second.toInt()) }
            SharedSettings.CURRENCY -> money.currency = value
            SharedSettings.MONEY_START -> value.toDoubleOrNull()?.let { money.startingBalance = it }
            SharedSettings.MONTH_DAY -> value.toIntOrNull()?.let { money.monthStartDay = it }
            SharedSettings.MAIN_BOOK -> money.mainLedgerName = value
        }
        run.text?.let { text ->
            write(context, dir, SettingsSync.fileName(LocalDateTime.now().format(STAMP), device), text)
            own.values.forEach { runCatching { it.delete() } }
        }
        sync.done(run)
        return if (run.apply.isEmpty()) null else " Took ${run.apply.size} setting(s) from the PC."
    }

    /** Written whole under a name nobody reads, then renamed, so half a file is never taken in. */
    private fun write(context: Context, dir: DocumentFile, name: String, text: String) {
        val part = dir.createFile("application/octet-stream", "$name.part")
            ?: throw IOException("Could not create a file in the shared folder.")
        try {
            context.contentResolver.openOutputStream(part.uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                ?: throw IOException("Could not write to the shared folder.")
            if (!part.renameTo(name)) throw IOException("Could not finish the file in the shared folder.")
        } catch (e: Exception) {
            runCatching { part.delete() }
            throw e
        }
    }

    /**
     * Call right after a backup was restored. What the restore brought back is sent to the PC; what it took away is not
     * deleted there, and comes back from it.
     */
    suspend fun restored(context: Context) = lock.withLock {
        if (!memoryFile(context).isFile) return@withLock
        val memory = load(context)
        engine(context).look(memory, RowLook.RESTORE)
        // Read the PC's file again, to get back what the backup did not have.
        memory.read.clear()
        save(context, memory)
    }
}

/** Runs the PC sync off the screen: when the app is opened and when it is left. */
class RowSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        RowSyncPhone.run(applicationContext)
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            if (!RowSyncPhone.isOn(context)) return
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork("row-sync", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<RowSyncWorker>().build())
        }
    }
}
