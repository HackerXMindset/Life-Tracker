package com.lifetracker.app.data

import java.time.Instant
import java.time.ZoneId

/**
 * The exact list of what was used in a phone period, in the order it happened: "6:31:12–6:34:40 pm · YouTube · 3 min 28 s".
 * Every line comes from one recorded stretch of one app (its start and end as the phone noted them), so nothing is rounded to
 * minutes and nothing is grouped. Pure, so the wording is tested.
 */
object PhoneSessionLines {
    /** The row on the Timeline shows this many lines; the full list is on the edit page. */
    const val ROW_LIMIT = 120

    private data class Stretch(val pkg: String, val from: Long, val to: Long)

    /** "6:31:12 pm", in [zone]. */
    fun clock(ms: Long, zone: ZoneId): String = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime().let { t ->
        val h = t.hour % 12
        "%d:%02d:%02d %s".format(if (h == 0) 12 else h, t.minute, t.second, if (t.hour < 12) "am" else "pm")
    }

    /** "6:31:12–6:34:40 pm" (am or pm once when both are the same), or both written out when they differ. */
    fun range(from: Long, to: Long, zone: ZoneId): String {
        val a = clock(from, zone)
        val b = clock(to, zone)
        return if (a.takeLast(2) == b.takeLast(2)) a.dropLast(3) + "–" + b else "$a–$b"
    }

    /** "42 s", "3 min 05 s" or "1 h 02 min 09 s": how long one stretch lasted, to the second. */
    fun length(ms: Long): String {
        val total = (ms / 1000L).coerceAtLeast(0L)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return when {
            h > 0 -> "%d h %02d min %02d s".format(h, m, s)
            m > 0 -> "%d min %02d s".format(m, s)
            else -> "$s s"
        }
    }

    /** Every stretch of [block] as one line each, oldest first. [withNames] adds the app's name (leave it out when only one app was used). */
    fun lines(block: UsageDays.Block, zone: ZoneId, withNames: Boolean, limit: Int = ROW_LIMIT): List<String> {
        val names = block.apps.associate { it.pkg to it.label }
        val all = block.appSpans.flatMap { (pkg, spans) -> spans.map { Stretch(pkg, it.first, it.second) } }
            .sortedWith(compareBy<Stretch> { it.from }.thenBy { it.to })
        fun line(s: Stretch) = listOfNotNull(range(s.from, s.to, zone), if (withNames) names[s.pkg] ?: s.pkg else null, length(s.to - s.from)).joinToString(" · ")
        if (all.size <= limit) return all.map(::line)
        return all.take(limit).map(::line) + "… and ${all.size - limit} more (open Edit to see all of them)"
    }
}
