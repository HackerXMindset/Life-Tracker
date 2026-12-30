package com.lifetracker.app.sync

import com.lifetracker.app.data.PhoneDay
import com.lifetracker.app.data.PhoneDayFile
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/**
 * The phone's recorded days on this PC, in `phone-days.json`. Taken from the shared folder; days once received stay, even
 * after the phone stops sending them. Days deleted here are not brought back.
 */
class PhoneDayStore(
    dir: File,
    private val now: () -> Long = System::currentTimeMillis,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    private val file = File(dir, "phone-days.json")

    /** The last file taken in from each phone. */
    private val read = LinkedHashMap<String, String>()

    /** Date deleted here to the time it was deleted: nothing older than that comes back. */
    private val erased = LinkedHashMap<String, Long>()

    /** Which phone a kept day came from. */
    private val from = HashMap<String, String>()

    private val _days = MutableStateFlow<Map<String, PhoneDay>>(emptyMap())
    val days: StateFlow<Map<String, PhoneDay>> = _days

    init {
        runCatching {
            val root = JSONObject(file.readText())
            root.optJSONObject("read")?.let { o -> o.keys().forEach { read[it] = o.getString(it) } }
            root.optJSONObject("erased")?.let { o -> o.keys().forEach { erased[it] = o.getLong(it) } }
            val kept = root.getJSONObject("days")
            _days.value = kept.keys().asSequence().toList().associateWith { date ->
                val o = kept.getJSONObject(date)
                from[date] = o.optString("device")
                PhoneDay.fromJson(date, o)
            }
        }
    }

    /** Takes in what is new in [folder]. Returns the names of files that could not be read. */
    @Synchronized
    fun take(folder: File): List<String> {
        val files = folder.listFiles().orEmpty().filter { it.isFile }.associateBy { it.name }
        val unreadable = ArrayList<String>()
        val next = LinkedHashMap(_days.value)
        var changed = false
        for (name in PhoneDayFile.newest(files.keys.toList())) {
            val source = files.getValue(name)
            val device = PhoneDayFile.deviceOf(name)!!
            val stamp = "$name ${source.length()}"
            if (read[device] == stamp) continue
            val parsed = if (source.length() > PhoneDayFile.MAX_BYTES) null else runCatching { PhoneDayFile.parse(source.readText()) }.getOrNull()
            if (parsed == null) {
                unreadable += name
                continue
            }
            for (sent in parsed.days) {
                val day = allowed(sent)
                // An empty day clears what the same phone sent before; from a new or reset phone it clears nothing.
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
        val latest = minOf(last, LocalDate.ofInstant(java.time.Instant.ofEpochMilli(time), zone))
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

    private fun allowed(day: PhoneDay): PhoneDay {
        val cut = erased[day.date] ?: return day
        // The day's totals cannot be split, so a deleted day has none.
        return day.copy(steps = 0, phoneMinutes = 0, rows = day.rows.filter { it.startMs >= cut })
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
