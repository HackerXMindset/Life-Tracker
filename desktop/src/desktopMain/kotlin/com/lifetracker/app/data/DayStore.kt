package com.lifetracker.app.data

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/**
 * The other device's recorded days, kept in [file]. Taken from the shared folder; days once received stay, even after the
 * sender stops sending them. Days deleted here are not brought back.
 */
class DayStore(
    private val file: File,
    private val format: DayFiles,
    private val now: () -> Long = System::currentTimeMillis,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    /** A file in the shared folder, however this device reads it. */
    class Incoming(val name: String, val length: Long, val read: () -> String)

    /** The last file taken in from each device. */
    private val read = LinkedHashMap<String, String>()

    /** Date deleted here to the time it was deleted: nothing older than that comes back. */
    private val erased = LinkedHashMap<String, Long>()

    /** Which device a kept day came from. */
    private val from = HashMap<String, String>()

    private val _days = MutableStateFlow<Map<String, DeviceDay>>(emptyMap())
    val days: StateFlow<Map<String, DeviceDay>> = _days

    init {
        runCatching {
            val root = JSONObject(file.readText())
            root.optJSONObject("read")?.let { o -> o.keys().forEach { read[it] = o.getString(it) } }
            root.optJSONObject("erased")?.let { o -> o.keys().forEach { erased[it] = o.getLong(it) } }
            val kept = root.getJSONObject("days")
            _days.value = kept.keys().asSequence().toList().associateWith { date ->
                val o = kept.getJSONObject(date)
                from[date] = o.optString("device")
                DeviceDay.fromJson(date, o)
            }
        }
    }

    /** Takes in what is new in [folder]. Returns the names of files that could not be read. */
    fun take(folder: File): List<String> =
        take(folder.listFiles().orEmpty().filter { it.isFile }.map { f -> Incoming(f.name, f.length()) { f.readText() } })

    @Synchronized
    fun take(incoming: List<Incoming>): List<String> {
        val files = incoming.associateBy { it.name }
        val unreadable = ArrayList<String>()
        val next = LinkedHashMap(_days.value)
        var changed = false
        for (name in format.newest(files.keys.toList())) {
            val source = files.getValue(name)
            val device = format.deviceOf(name)!!
            val stamp = "$name ${source.length}"
            if (read[device] == stamp) continue
            val parsed = if (source.length > DayFiles.MAX_BYTES) null else runCatching { format.parse(source.read()) }.getOrNull()
            if (parsed == null) {
                unreadable += name
                continue
            }
            for (sent in parsed.days) {
                val day = allowed(sent)
                // An empty day clears what the same device sent before; from a new or reset one it clears nothing.
                if (day.isEmpty && from[day.date] != device) continue
                if (day.isEmpty) {
                    next.remove(day.date)
                    from.remove(day.date)
                } else {
                    next[day.date] = day
                    from[day.date] = device
                }
            }
            read[device] = stamp
            changed = true
        }
        if (changed) {
            _days.value = next
            save()
        }
        return unreadable
    }

    /** Deletes the days [first] to [last], both included. Returns how many records went. */
    @Synchronized
    fun erase(first: LocalDate, last: LocalDate): Int {
        val time = now()
        var count = 0
        val next = LinkedHashMap(_days.value)
        var date = first
        val latest = minOf(last, Instant.ofEpochMilli(time).atZone(zone).toLocalDate())
        while (!date.isAfter(latest)) {
            val key = date.toString()
            erased[key] = time
            next.remove(key)?.let { count += it.rows.size }
            from.remove(key)
            date = date.plusDays(1)
        }
        _days.value = next
        save()
        return count
    }

    private fun allowed(day: DeviceDay): DeviceDay {
        val cut = erased[day.date] ?: return day
        // The day's totals cannot be split, so a deleted day has none.
        return day.copy(steps = 0, activeMinutes = 0, byActivity = emptyMap(), rows = day.rows.filter { it.startMs >= cut })
    }

    private fun save() {
        val kept = JSONObject()
        for ((date, day) in _days.value) kept.put(date, day.toJson().put("device", from[date].orEmpty()))
        val root = JSONObject().put("read", JSONObject(read as Map<*, *>)).put("erased", JSONObject(erased as Map<*, *>)).put("days", kept)
        file.absoluteFile.parentFile?.mkdirs()
        val part = File(file.absolutePath + ".part")
        part.writeText(root.toString())
        Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
}
