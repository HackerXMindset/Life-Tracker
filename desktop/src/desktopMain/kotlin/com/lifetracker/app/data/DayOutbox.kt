package com.lifetracker.app.data

import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/**
 * Makes this device's days ready to send, and remembers them in [file]. The last [DAYS] days are worked out once a day (and
 * when [prepare]'s signature changes); the last [FRESH] every time. The receiver keeps what it got, so older days stay there.
 */
class DayOutbox(private val file: File, private val format: DayFiles) {
    /** What to write, under [name]; [changed] is false when it is what was last sent. */
    class Ready(val text: String, val name: String, val device: String, val changed: Boolean, internal val state: JSONObject)

    suspend fun prepare(today: LocalDate, stamp: String, signature: String, make: suspend (LocalDate) -> DeviceDay): Ready {
        val cache = load()
        val device = cache.optString("device").ifBlank { UUID.randomUUID().toString().replace("-", "").take(8) }
        val kept = cache.optJSONObject("days") ?: JSONObject()
        val everything = cache.optString("full") != today.toString() || cache.optString("show") != signature
        // Days with deleted records are sent however old, so the other device drops them too.
        val deleted = cache.optJSONArray("deleted")?.let { a -> (0 until a.length()).map { LocalDate.parse(a.getString(it)) } }.orEmpty()
        val dates = ((0 until DAYS).map { today.minusDays(it.toLong()) } + deleted).distinct()
        val days = dates.map { date ->
            val old = kept.optJSONObject(date.toString())
            if (old != null && !everything && date.isBefore(today.minusDays(FRESH - 1L))) {
                DeviceDay.fromJson(date.toString(), old)
            } else {
                make(date)
            }
        }
        val text = format.write(days, device)
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
        val all = JSONObject()
        days.forEach { all.put(it.date, it.toJson()) }
        val state = JSONObject().put("device", device).put("full", today.toString()).put("show", signature).put("sent", digest)
            .put("days", all).put("deleted", cache.optJSONArray("deleted") ?: JSONArray())
        return Ready(text, format.fileName(stamp, device), device, digest != cache.optString("sent"), state)
    }

    /** Call after [ready] is in the folder. */
    fun done(ready: Ready) {
        // Records deleted while it was being made must not be forgotten: keep their days, and work everything out again.
        val deletedSince = load().optJSONArray("deleted")
        if (deletedSince != null && deletedSince.toString() != ready.state.optJSONArray("deleted")?.toString()) {
            ready.state.put("deleted", deletedSince).remove("full")
        }
        save(ready.state)
    }

    /** Records from [first] to [last] were deleted: work everything out again, and keep sending those days. */
    fun deleted(first: LocalDate, last: LocalDate) {
        val cache = load()
        val dates = cache.optJSONArray("deleted")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty().toMutableSet()
        var date = first
        // A range typed by hand could be huge; only days that could have been sent matter.
        while (!date.isAfter(last) && dates.size < MOST_DELETED) {
            dates += date.toString()
            date = date.plusDays(1)
        }
        cache.put("deleted", JSONArray(dates.sorted())).remove("full")
        save(cache)
    }

    private fun load(): JSONObject = runCatching { JSONObject(file.readText()) }.getOrNull() ?: JSONObject()

    private fun save(state: JSONObject) {
        file.absoluteFile.parentFile?.mkdirs()
        file.writeText(state.toString())
    }

    companion object {
        const val DAYS = 90
        const val FRESH = 3
        private const val MOST_DELETED = 800
    }
}
