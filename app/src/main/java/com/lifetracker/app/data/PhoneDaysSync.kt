package com.lifetracker.app.data

import android.content.Context
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.StateFlow

/**
 * The recorded days that cross between this phone and the PC through the shared folder: the phone's own go out, and the
 * PC's come in and are kept here for the Timeline.
 */
object PhoneDaysSync {
    private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS")

    @Volatile private var pcStore: DayStore? = null

    private fun pc(context: Context): DayStore = pcStore ?: synchronized(this) {
        pcStore ?: DayStore(File(context.applicationContext.filesDir, "pc-days.json"), DayFiles.PC).also { pcStore = it }
    }

    /** What the PC sent, by ISO date. */
    fun pcDays(context: Context): StateFlow<Map<String, DeviceDay>> = pc(context).days

    /** Writes this phone's days. [write] puts a whole file in the folder. */
    internal suspend fun send(context: Context, dir: DocumentFile, write: (String, String) -> Unit) {
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val show = PhoneDays.show(context)
        val db = AppDatabase.get(context)
        val outbox = DayOutbox(File(context.applicationContext.filesDir, "phone-days.json"), DayFiles.PHONE)
        val ready = outbox.prepare(LocalDate.now(zone), LocalDateTime.now().format(STAMP), show.toString()) { date ->
            PhoneDays.build(date, zone, PhoneDays.read(db, date, zone, show, now), show, now)
        }
        fun own() = dir.listFiles().filter { f -> f.isFile && f.name?.let { DayFiles.PHONE.deviceOf(it) == ready.device } == true }
        if (ready.changed || own().isEmpty()) {
            write(ready.name, ready.text)
            // Only the newest is needed: it holds all the days.
            own().sortedByDescending { it.name }.drop(1).forEach { runCatching { it.delete() } }
        }
        outbox.done(ready)
    }

    /** Takes in the PC's days. Returns the names of files that could not be read. */
    internal fun receive(context: Context, dir: DocumentFile): List<String> {
        val incoming = dir.listFiles().filter { it.isFile }.mapNotNull { f ->
            val name = f.name ?: return@mapNotNull null
            if (DayFiles.PC.deviceOf(name) == null) return@mapNotNull null
            DayStore.Incoming(name, f.length()) {
                context.contentResolver.openInputStream(f.uri)?.use { it.reader().readText() } ?: error("Could not open $name")
            }
        }
        return pc(context).take(incoming)
    }
}
