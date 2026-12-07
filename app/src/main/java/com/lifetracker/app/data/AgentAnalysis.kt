package com.lifetracker.app.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * The assistant's analysis engine. The assistant picks metrics and a period; the numbers (averages, best and worst days, weekday pattern,
 * trend, how two metrics move together) are worked out here, never by the model, so what it tells the user can be trusted. Pure, so it is tested.
 */
object AgentAnalysis {
    /** One number per day. A day that is not in [values] has no data (which is different from zero). */
    class Series(val name: String, val unit: String, val values: Map<String, Double>)

    const val MIN_PAIR_DAYS = 7
    const val TABLE_DAYS = 35
    const val MAX_METRICS = 6

    private val WEEKDAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    fun fmt(n: Double): String = when {
        abs(n) >= 1000 -> String.format(Locale.ENGLISH, "%,.0f", n)
        n == Math.rint(n) -> n.toLong().toString()
        abs(n) >= 100 -> String.format(Locale.ENGLISH, "%.0f", n)
        else -> String.format(Locale.ENGLISH, "%.1f", n)
    }

    /** Splits a stretch [startMs, endMs) at local midnights: the date and the milliseconds that fall on it. */
    fun splitByDay(startMs: Long, endMs: Long, zone: ZoneId): List<Pair<String, Long>> {
        if (endMs <= startMs) return emptyList()
        val out = ArrayList<Pair<String, Long>>()
        var day = Instant.ofEpochMilli(startMs).atZone(zone).toLocalDate()
        var from = startMs
        var guard = 0
        while (from < endMs && guard++ < 400) {
            val next = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val to = minOf(endMs, next)
            out += day.toString() to (to - from)
            from = to
            day = day.plusDays(1)
        }
        return out
    }

    fun dateOf(ms: Long, zone: ZoneId): String = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate().toString()

    /** Adds [value] to the day [date] of [into]. */
    fun add(into: MutableMap<String, Double>, date: String, value: Double) {
        into[date] = (into[date] ?: 0.0) + value
    }

    /** Gives every day of the period a value (0 when there is none): for things where "nothing logged" really means none, like spending. */
    fun zeroFill(values: Map<String, Double>, from: LocalDate, to: LocalDate): Map<String, Double> {
        val out = LinkedHashMap<String, Double>()
        var d = from
        while (!d.isAfter(to)) {
            out[d.toString()] = values[d.toString()] ?: 0.0
            d = d.plusDays(1)
        }
        return out
    }

    fun median(xs: List<Double>): Double {
        if (xs.isEmpty()) return 0.0
        val s = xs.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }

    /** Pearson's r of two equally long lists, or null when either does not vary or there are fewer than two pairs. */
    fun correlation(a: List<Double>, b: List<Double>): Double? {
        if (a.size != b.size || a.size < 2) return null
        val ma = a.average()
        val mb = b.average()
        var sab = 0.0
        var saa = 0.0
        var sbb = 0.0
        for (i in a.indices) {
            val x = a[i] - ma
            val y = b[i] - mb
            sab += x * y
            saa += x * x
            sbb += y * y
        }
        if (saa <= 1e-12 || sbb <= 1e-12) return null
        return sab / sqrt(saa * sbb)
    }

    fun strength(r: Double): String {
        val m = abs(r)
        val word = when {
            m < 0.2 -> "no real link"
            m < 0.4 -> "weak"
            m < 0.6 -> "moderate"
            m < 0.8 -> "strong"
            else -> "very strong"
        }
        return if (m < 0.2) word else word + (if (r > 0) " positive" else " negative")
    }

    /** The statistics of one metric, as lines. */
    fun describe(s: Series, from: String, to: String): String {
        val rows = s.values.filter { it.key in from..to }.toSortedMap()
        val unit = if (s.unit.isEmpty()) "" else " ${s.unit}"
        if (rows.isEmpty()) return "${s.name}: no data in this period."
        val xs = rows.values.toList()
        val out = StringBuilder()
        val lo = rows.minByOrNull { it.value }!!
        val hi = rows.maxByOrNull { it.value }!!
        out.append("${s.name}: ${rows.size} days with data, average ${fmt(xs.average())}$unit, median ${fmt(median(xs))}, lowest ${fmt(lo.value)} (${EntryFilter.shortDate(lo.key)}), highest ${fmt(hi.value)} (${EntryFilter.shortDate(hi.key)}), total ${fmt(xs.sum())}$unit\n")
        val byWeekday = rows.entries.groupBy { runCatching { LocalDate.parse(it.key).dayOfWeek.value }.getOrDefault(1) }
        if (rows.size >= 14) {
            out.append("  By weekday (average): " + (1..7).filter { byWeekday.containsKey(it) }.joinToString(", ") { d -> WEEKDAYS[d - 1] + " " + fmt(byWeekday[d]!!.map { it.value }.average()) } + "\n")
            val half = xs.size / 2
            val first = xs.take(half).average()
            val second = xs.drop(xs.size - half).average()
            if (first > 0 && half >= 5) {
                val change = (second - first) / first * 100
                out.append("  Trend: the later half averages ${fmt(second)} against ${fmt(first)} in the earlier half (" + (if (abs(change) < 5) "about the same" else (if (change > 0) "+" else "") + fmt(change) + "%") + ")\n")
            }
        }
        val months = rows.entries.groupBy { it.key.take(7) }
        if (months.size >= 2) out.append("  By month (average): " + months.entries.joinToString(", ") { (m, l) -> m + " " + fmt(l.map { it.value }.average()) } + "\n")
        return out.toString().trimEnd()
    }

    /** How two metrics move together on the days that have both. */
    fun pair(a: Series, b: Series, from: String, to: String): String {
        val days = a.values.keys.filter { it in from..to && b.values.containsKey(it) }.sorted()
        val title = "${a.name} and ${b.name}"
        if (days.size < MIN_PAIR_DAYS) return "$title: only ${days.size} days have both, too few to say anything (need $MIN_PAIR_DAYS)."
        val xa = days.map { a.values[it]!! }
        val xb = days.map { b.values[it]!! }
        val r = correlation(xa, xb) ?: return "$title: one of them hardly changes, so there is nothing to compare."
        val out = StringBuilder("$title: r = ${String.format(Locale.ENGLISH, "%+.2f", r)} over ${days.size} days (${strength(r)}).")
        val cut = median(xa)
        val high = days.indices.filter { xa[it] > cut }
        val low = days.indices.filter { xa[it] <= cut }
        if (high.size >= 3 && low.size >= 3) {
            val unitB = if (b.unit.isEmpty()) "" else " ${b.unit}"
            out.append(" On days when ${a.name} was above ${fmt(cut)}, ${b.name} averaged ${fmt(high.map { xb[it] }.average())}$unitB (${high.size} days); on the others ${fmt(low.map { xb[it] }.average())}$unitB (${low.size} days).")
        }
        // The same, with b taken from the NEXT day (does today's a show up in tomorrow's b?).
        val next = days.mapNotNull { d ->
            val n = LocalDate.parse(d).plusDays(1).toString()
            b.values[n]?.let { a.values[d]!! to it }
        }
        if (next.size >= MIN_PAIR_DAYS) {
            val rn = correlation(next.map { it.first }, next.map { it.second })
            if (rn != null && abs(rn) >= 0.3) out.append(" With ${b.name} taken from the next day: r = ${String.format(Locale.ENGLISH, "%+.2f", rn)} (${strength(rn)}).")
        }
        return out.toString()
    }

    /** The whole analysis: each metric, a day table for short periods, and every pair of metrics. */
    fun report(series: List<Series>, from: String, to: String): String {
        val list = series.take(MAX_METRICS)
        val span = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.parse(from), LocalDate.parse(to)) + 1
        val out = StringBuilder("ANALYSIS $from to $to ($span days). All numbers below were worked out by the app.\n")
        list.forEach { out.append(describe(it, from, to)).append('\n') }
        if (span <= TABLE_DAYS) {
            out.append("Day by day (").append(list.joinToString(" | ") { it.name }).append("):\n")
            var d = LocalDate.parse(from)
            val end = LocalDate.parse(to)
            while (!d.isAfter(end)) {
                val key = d.toString()
                val cells = list.map { s -> s.values[key]?.let { fmt(it) } ?: "-" }
                if (cells.any { it != "-" }) out.append("${EntryFilter.shortDate(key)} ${WEEKDAYS[d.dayOfWeek.value - 1]}: ${cells.joinToString(" | ")}\n")
                d = d.plusDays(1)
            }
        }
        if (list.size >= 2) {
            out.append("How they move together:\n")
            for (i in list.indices) for (j in i + 1 until list.size) out.append("- ").append(pair(list[i], list[j], from, to)).append('\n')
            out.append("(A link is not proof that one causes the other.)\n")
        }
        return out.toString().trimEnd()
    }
}
