package com.lifetracker.app.data

import android.content.Context
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.json.JSONObject

/**
 * Puts the phone's recorded days in the shared folder. The last [DAYS] days are worked out once a day (and when a Timeline
 * setting changes); the last [FRESH] every time. The PC keeps what it has received, so older days stay there.
 */
internal object PhoneDaysSync {
    private const val DAYS = 90
    private const val FRESH = 3
    private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS")

    private fun cacheFile(context: Context) = File(context.applicationContext.filesDir, "phone-days.json")

    /** True when a new file went out. [write] puts a whole file in the folder. */
    suspend fun send(context: Context, dir: DocumentFile, device: String, write: (String, String) -> Unit): Boolean {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val now = System.currentTimeMillis()
        val show = PhoneDays.show(context)

        val file = cacheFile(context)
        val cache = runCatching { JSONObject(file.readText()) }.getOrNull() ?: JSONObject()
        val kept = cache.optJSONObject("days") ?: JSONObject()
        val everything = cache.optString("full") != today.toString() || cache.optString("show") != show.toString()
        val db = AppDatabase.get(context)
        val days = (0 until DAYS).map { today.minusDays(it.toLong()) }.map { date ->
            val old = kept.optJSONObject(date.toString())
            if (old != null && !everything && date.isBefore(today.minusDays(FRESH - 1L))) {
                PhoneDay.fromJson(date.toString(), old)
            } else {
                PhoneDays.build(date, zone, PhoneDays.read(db, date, zone, show, now), show, now)
            }
        }

        val text = PhoneDayFile.write(days, device)
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
        fun own() = dir.listFiles().filter { f -> f.isFile && f.name?.let { PhoneDayFile.deviceOf(it) == device } == true }
        val wrote = digest != cache.optString("sent") || own().isEmpty()
        if (wrote) {
            write(PhoneDayFile.fileName(LocalDateTime.now().format(STAMP), device), text)
            // Only the newest is needed: it holds all the days.
            own().sortedByDescending { it.name }.drop(1).forEach { runCatching { it.delete() } }
        }
        val all = JSONObject()
        days.forEach { all.put(it.date, it.toJson()) }
        file.writeText(JSONObject().put("full", today.toString()).put("show", show.toString()).put("sent", digest).put("days", all).toString())
        return wrote
    }
}
