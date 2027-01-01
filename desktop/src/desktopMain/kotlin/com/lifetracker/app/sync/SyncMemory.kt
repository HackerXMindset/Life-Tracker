package com.lifetracker.app.sync

import com.lifetracker.app.data.streak.HabitDayMarks
import com.lifetracker.app.data.streak.StreakBackupWriter
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.json.JSONObject

/** What the folder sync remembers between runs, kept in one small file next to the database. */
class SyncMemory(private val file: File) {
    /** This PC's name in the file names, made once. */
    var device: String = ""
    /** False until the habits here have been looked at once. */
    var started: Boolean = false
    /** Changed here, id to milliseconds. Sent in every file. */
    val changes = LinkedHashMap<String, Long>()
    /** Deleted here or on another device, id to milliseconds. */
    val deleted = LinkedHashMap<String, Long>()
    /** The latest change heard of from other devices, id to milliseconds. Never sent. */
    val seen = LinkedHashMap<String, Long>()
    /** What each habit and note looked like last time, to notice changes made here. */
    val marks = LinkedHashMap<String, String>()
    /** When each habit's details date from, and what they looked like, to notice edits apart from ticks. */
    val edited = LinkedHashMap<String, Long>()
    val editMarks = LinkedHashMap<String, String>()
    /** The last file read from each other device. */
    val read = LinkedHashMap<String, String>()
    var sent: String = ""
    /** When each habit day was last ticked or un-ticked. */
    var days: HabitDayMarks = HabitDayMarks()

    init {
        val o = runCatching { JSONObject(file.readText()) }.getOrNull()
        if (o != null) {
            device = o.optString("device")
            started = o.optBoolean("started")
            sent = o.optString("sent")
            days = HabitDayMarks.parse(o.optString("days").ifEmpty { null })
            times(o, "changes", changes)
            times(o, "deleted", deleted)
            times(o, "seen", seen)
            times(o, "edited", edited)
            words(o, "editMarks", editMarks)
            words(o, "marks", marks)
            words(o, "read", read)
        }
        if (device.isBlank()) device = StreakBackupWriter.newDeviceId()
    }

    private fun times(o: JSONObject, key: String, into: MutableMap<String, Long>) {
        val m = o.optJSONObject(key) ?: return
        for (id in m.keys()) into[id] = m.optLong(id)
    }

    private fun words(o: JSONObject, key: String, into: MutableMap<String, String>) {
        val m = o.optJSONObject(key) ?: return
        for (id in m.keys()) into[id] = m.optString(id)
    }

    fun save() {
        val o = JSONObject().put("device", device).put("started", started).put("sent", sent).put("days", days.toText())
        listOf("changes" to changes, "deleted" to deleted, "seen" to seen, "edited" to edited, "editMarks" to editMarks, "marks" to marks, "read" to read).forEach { (key, map) ->
            o.put(key, JSONObject().also { m -> map.forEach { (id, v) -> m.put(id, v) } })
        }
        file.absoluteFile.parentFile?.mkdirs()
        val part = File(file.path + ".part")
        part.writeText(o.toString())
        Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
}
