package com.lifetracker.app.data

import java.io.File
import java.security.MessageDigest
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/*
 * The few settings that mean the same on the phone and the PC, both ways through the shared folder. Each device writes its
 * own file with every value and when it last changed; the newer change wins. A value never touched loses to one that was.
 */

/** The shared settings as text, so both apps hold them the same way. */
object SharedSettings {
    const val WATER = "water"
    const val WEIGHT_GOAL = "weightGoal"
    const val FAST = "fast"
    const val CURRENCY = "currency"
    const val MONEY_START = "moneyStart"
    const val MONTH_DAY = "monthStartDay"
    const val MAIN_BOOK = "mainBook"

    val DEFAULTS = mapOf(
        WATER to "3000,250", WEIGHT_GOAL to "0.00", FAST to "0,16", CURRENCY to "₹", MONEY_START to "0.00", MONTH_DAY to "1", MAIN_BOOK to "Main",
    )

    fun water(goalMl: Int, glassMl: Int) = "$goalMl,$glassMl"
    fun fast(startMs: Long, goalHours: Int) = "$startMs,$goalHours"

    /** Two decimals, since the phone keeps a weight less exactly than the PC does. */
    fun decimal(value: Double): String = String.format(Locale.ROOT, "%.2f", value)

    /** The two numbers of [water] or [fast], or null when [text] is not two numbers. */
    fun pair(text: String): Pair<Long, Long>? {
        val parts = text.split(",")
        if (parts.size != 2) return null
        return (parts[0].toLongOrNull() ?: return null) to (parts[1].toLongOrNull() ?: return null)
    }
}

/** When each shared setting last changed on this device, kept in [file]. */
class SettingsSync(private val file: File, private val phone: Boolean, private val now: () -> Long = System::currentTimeMillis) {
    /** What to change here, and the file to write (null when the folder already says it). */
    class Run(val apply: Map<String, String>, val text: String?, internal val state: JSONObject)

    private class Mark(var time: Long, var value: String)

    /**
     * [current] is every shared setting as it is here, [others] the other devices' files. With [again] the file is given
     * even when it says nothing new. Call [done] after applying and writing.
     */
    fun run(current: Map<String, String>, others: List<String>, device: String, again: Boolean): Run {
        val saved = runCatching { JSONObject(file.readText()) }.getOrNull() ?: JSONObject()
        val marks = read(saved.optJSONObject("values"))
        for ((key, value) in current) {
            val mark = marks[key]
            when {
                mark == null -> marks[key] = Mark(if (value == SharedSettings.DEFAULTS[key]) 0L else 1L, value)
                mark.value != value -> {
                    mark.time = maxOf(now(), mark.time + 1)
                    mark.value = value
                }
            }
        }
        val apply = LinkedHashMap<String, String>()
        for (other in others) {
            val root = runCatching { JSONObject(other) }.getOrNull()?.takeIf { it.optString("app") == APP } ?: continue
            val theirPhone = root.optBoolean("phone")
            for ((key, theirs) in read(root.optJSONObject("values"))) {
                val mine = marks[key] ?: continue
                if (theirs.value == mine.value) {
                    mine.time = maxOf(mine.time, theirs.time)
                } else if (theirs.time > mine.time || (theirs.time == mine.time && theirs.time > 0 && theirPhone && !phone)) {
                    mine.time = theirs.time
                    mine.value = theirs.value
                    apply[key] = theirs.value
                }
            }
        }
        val values = JSONObject()
        marks.keys.sorted().forEach { values.put(it, JSONArray().put(marks.getValue(it).time).put(marks.getValue(it).value)) }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(marks.keys.sorted().joinToString("\n") { "$it=${marks.getValue(it).time}:${marks.getValue(it).value}" }.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val text = if (digest == saved.optString("sent") && !again) null else {
            JSONObject().put("app", APP).put("device", device).put("phone", phone).put("values", values).toString()
        }
        return Run(apply, text, JSONObject().put("values", values).put("sent", digest))
    }

    fun done(run: Run) {
        file.absoluteFile.parentFile?.mkdirs()
        file.writeText(run.state.toString())
    }

    private fun read(o: JSONObject?): LinkedHashMap<String, Mark> {
        val out = LinkedHashMap<String, Mark>()
        if (o == null) return out
        for (key in o.keys().asSequence().toList()) {
            val a = o.optJSONArray(key) ?: continue
            if (key in SharedSettings.DEFAULTS) out[key] = Mark(a.optLong(0), a.optString(1))
        }
        return out
    }

    companion object {
        const val APP = "kairos-settings"
        const val MAX_BYTES = 100_000L

        fun fileName(stamp: String, device: String): String = "${APP}_${stamp}_$device.kairos"

        /** Which device wrote [name], or null when it is not one of these files. */
        fun deviceOf(name: String): String? =
            if (!name.startsWith("${APP}_") || !name.endsWith(".kairos") || name.contains("sync-conflict")) null
            else name.removeSuffix(".kairos").substringAfterLast('_')

        /** The newest file of each device other than [own]. */
        fun newestOfOthers(names: List<String>, own: String): List<String> =
            names.filter { deviceOf(it) != null && deviceOf(it) != own }.groupBy { deviceOf(it) }.map { (_, files) -> files.maxOrNull()!! }
    }
}
