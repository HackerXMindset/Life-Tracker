package com.lifetracker.app.data

import org.json.JSONArray
import org.json.JSONObject

/*
 * What the phone recorded by itself (apps, places, trips, calls, sleep, charging), worked out a day at a time and put in
 * the folder shared with the PC. It goes one way only: the PC shows it and never changes it.
 */

/** One thing the phone recorded. [kind] is one of app, place, trip, call, sleep, nap, workout or charge. */
data class PhoneRow(val startMs: Long, val endMs: Long, val kind: String, val title: String, val detail: String = "")

/** A day as the phone saw it. [date] is ISO (2026-12-31). */
data class PhoneDay(val date: String, val steps: Int, val phoneMinutes: Int, val rows: List<PhoneRow>) {
    val isEmpty: Boolean get() = rows.isEmpty() && steps == 0 && phoneMinutes == 0

    fun toJson(): JSONObject {
        val list = JSONArray()
        for (r in rows) list.put(JSONObject().put("s", r.startMs).put("e", r.endMs).put("k", r.kind).put("t", r.title).put("d", r.detail))
        return JSONObject().put("steps", steps).put("phone", phoneMinutes).put("rows", list)
    }

    companion object {
        fun fromJson(date: String, o: JSONObject): PhoneDay {
            val list = o.optJSONArray("rows") ?: JSONArray()
            val rows = (0 until list.length()).mapNotNull { i ->
                val r = list.optJSONObject(i) ?: return@mapNotNull null
                val start = r.optLong("s")
                if (start <= 0L) null else PhoneRow(start, maxOf(r.optLong("e"), start), r.optString("k"), r.optString("t"), r.optString("d"))
            }
            return PhoneDay(date, o.optInt("steps"), o.optInt("phone"), rows)
        }
    }
}

object PhoneDayFile {
    const val APP = "kairos-phone"
    const val FORMAT = 1
    const val MAX_BYTES = 30L * 1024 * 1024
    private const val PREFIX = "kairos-phone_"
    private val DATE = Regex("\\d{4}-\\d{2}-\\d{2}")

    /** What a file says: who wrote it and its days. */
    class Parsed(val device: String, val days: List<PhoneDay>)

    fun fileName(stamp: String, device: String): String = "$PREFIX${stamp}_$device.kairos"

    /** Which device wrote [name], or null when it is not one of these files. */
    fun deviceOf(name: String): String? =
        if (!name.startsWith(PREFIX) || !name.endsWith(".kairos") || name.contains("sync-conflict")) null
        else name.removeSuffix(".kairos").substringAfterLast('_')

    /** The newest file of each device. */
    fun newest(names: List<String>): List<String> =
        names.filter { deviceOf(it) != null }.groupBy { deviceOf(it)!! }.map { (_, files) -> files.max() }

    fun write(days: List<PhoneDay>, device: String): String {
        val all = JSONObject()
        days.sortedBy { it.date }.forEach { all.put(it.date, it.toJson()) }
        return JSONObject().put("app", APP).put("format", FORMAT).put("device", device).put("days", all).toString()
    }

    /** Null when this is not a file this version understands. */
    fun parse(text: String): Parsed? {
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return null
        if (root.optString("app") != APP || root.optInt("format") != FORMAT) return null
        val all = root.optJSONObject("days") ?: return null
        val days = all.keys().asSequence().toList().filter { DATE.matches(it) }.sorted()
            .mapNotNull { date -> all.optJSONObject(date)?.let { PhoneDay.fromJson(date, it) } }
        return Parsed(root.optString("device"), days)
    }
}
