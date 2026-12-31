package com.lifetracker.app.data

import org.json.JSONArray
import org.json.JSONObject

/*
 * What a device recorded by itself, worked out a day at a time and put in the folder shared by the phone and the PC. The
 * phone's days (apps, places, trips, calls, sleep, charging) and the PC's (programs, websites, focus sessions) each go one
 * way: the other device shows them and never changes them.
 */

/** One recorded thing. [kind] is app, place, trip, call, sleep, nap, workout, charge, focus, program or site. */
data class DayRow(val startMs: Long, val endMs: Long, val kind: String, val title: String, val detail: String = "")

/**
 * A day as one device saw it. [date] is ISO (2026-12-31). [activeMinutes] is the time on that device, and [byActivity]
 * the part of it that counts as each activity, by the activity's id (only the PC says this).
 */
data class DeviceDay(val date: String, val steps: Int, val activeMinutes: Int, val rows: List<DayRow>, val byActivity: Map<String, Int> = emptyMap()) {
    val isEmpty: Boolean get() = rows.isEmpty() && steps == 0 && activeMinutes == 0

    fun toJson(): JSONObject {
        val list = JSONArray()
        for (r in rows) list.put(JSONObject().put("s", r.startMs).put("e", r.endMs).put("k", r.kind).put("t", r.title).put("d", r.detail))
        val out = JSONObject().put("steps", steps).put("phone", activeMinutes).put("rows", list)
        if (byActivity.isNotEmpty()) out.put("by", JSONObject().also { by -> byActivity.forEach { (id, minutes) -> by.put(id, minutes) } })
        return out
    }

    companion object {
        fun fromJson(date: String, o: JSONObject): DeviceDay {
            val list = o.optJSONArray("rows") ?: JSONArray()
            val rows = (0 until list.length()).mapNotNull { i ->
                val r = list.optJSONObject(i) ?: return@mapNotNull null
                val start = r.optLong("s")
                if (start <= 0L) null else DayRow(start, maxOf(r.optLong("e"), start), r.optString("k"), r.optString("t"), r.optString("d"))
            }
            val by = o.optJSONObject("by")
            val activities = by?.keys()?.asSequence()?.toList()?.associateWith { by.optInt(it) }.orEmpty()
            return DeviceDay(date, o.optInt("steps"), o.optInt("phone"), rows, activities)
        }
    }
}

/** The files of one kind of device. */
class DayFiles private constructor(val app: String) {
    private val prefix = "${app}_"

    /** What a file says: who wrote it and its days. */
    class Parsed(val device: String, val days: List<DeviceDay>)

    fun fileName(stamp: String, device: String): String = "$prefix${stamp}_$device.kairos"

    /** Which device wrote [name], or null when it is not one of these files. */
    fun deviceOf(name: String): String? =
        if (!name.startsWith(prefix) || !name.endsWith(".kairos") || name.contains("sync-conflict")) null
        else name.removeSuffix(".kairos").substringAfterLast('_')

    /** The newest file of each device. */
    fun newest(names: List<String>): List<String> =
        names.filter { deviceOf(it) != null }.groupBy { deviceOf(it)!! }.map { (_, files) -> files.maxOrNull()!! }

    fun write(days: List<DeviceDay>, device: String): String {
        val all = JSONObject()
        days.sortedBy { it.date }.forEach { all.put(it.date, it.toJson()) }
        return JSONObject().put("app", app).put("format", FORMAT).put("device", device).put("days", all).toString()
    }

    /** Null when this is not a file of this kind that this version understands. */
    fun parse(text: String): Parsed? {
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return null
        if (root.optString("app") != app || root.optInt("format") != FORMAT) return null
        val all = root.optJSONObject("days") ?: return null
        val days = all.keys().asSequence().toList().filter { DATE.matches(it) }.sorted()
            .mapNotNull { date -> all.optJSONObject(date)?.let { DeviceDay.fromJson(date, it) } }
        return Parsed(root.optString("device"), days)
    }

    companion object {
        const val FORMAT = 1
        const val MAX_BYTES = 30L * 1024 * 1024
        private val DATE = Regex("\\d{4}-\\d{2}-\\d{2}")

        val PHONE = DayFiles("kairos-phone")
        val PC = DayFiles("kairos-pc")
    }
}
