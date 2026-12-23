package com.lifetracker.app.timeline

import com.lifetracker.app.data.ProgramBlockEntity
import com.lifetracker.app.data.SiteVisitEntity
import java.time.LocalDate
import java.time.ZoneId

/** One stretch of the day as the screen shows it: a program, or (while a browser was in front) a website. */
data class Segment(
    val startMs: Long,
    val endMs: Long,
    /** The program's file name, such as `Code.exe`. */
    val process: String,
    /** The website, when a browser was in front and the extension said which one. Null for everything else. */
    val site: String?,
    val title: String?,
    /** A category the person gave this very period, over the rules. Null: the rules decide. */
    val categoryId: String? = null,
) {
    val durationMs: Long get() = endMs - startMs
    /** What to call it: the site if there is one, else the program without `.exe`. */
    val name: String get() = site ?: DayView.programName(process)
}

/** How long one program or one website took. */
data class Total(val name: String, val ms: Long)

/**
 * Turns what was saved into what a day looks like (phase 3 step 5 and phase 4).
 *
 * Program blocks say which program was in front and are the truth about time: websites only rename parts of a browser's block, so a
 * site can never add time, and a tab playing in a browser that is behind another window counts for nothing.
 */
object DayView {
    private val BROWSERS = setOf("brave", "chrome", "msedge")

    fun programName(process: String): String =
        if (process.lowercase().endsWith(".exe")) process.dropLast(4) else process

    fun isBrowser(process: String): Boolean = programName(process).lowercase() in BROWSERS

    /** The first and last moment (exclusive) of [date] where you are. Days with a clock change are 23 or 25 hours long. */
    fun dayRange(date: LocalDate, zone: ZoneId): LongRange {
        val from = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return from until to
    }

    /**
     * The day in order. Blocks and visits are cut to [fromMs] .. [toMs]; inside a browser block, the parts covered by a visit carry the
     * site, and the rest stay plain "brave". Neighbouring pieces of the same program and site are joined.
     */
    fun segments(blocks: List<ProgramBlockEntity>, visits: List<SiteVisitEntity>, fromMs: Long, toMs: Long): List<Segment> {
        val sites = visits.filter { it.endMs > fromMs && it.startMs < toMs && it.endMs > it.startMs }.sortedBy { it.startMs }
        val out = ArrayList<Segment>()
        var covered = fromMs // blocks should not overlap; if they ever do, the later one starts where the earlier one ended
        for (b in blocks.sortedBy { it.startMs }) {
            val start = maxOf(b.startMs, covered, fromMs)
            val end = minOf(b.endMs, toMs)
            if (end <= start) continue
            covered = end
            if (!isBrowser(b.process)) {
                add(out, Segment(start, end, b.process, null, b.title))
                continue
            }
            var at = start
            for (v in sites) {
                if (v.endMs <= at) continue
                if (v.startMs >= end) break
                val from = maxOf(v.startMs, at)
                val to = minOf(v.endMs, end)
                if (from > at) add(out, Segment(at, from, b.process, null, b.title))
                add(out, Segment(from, to, b.process, v.site, v.title ?: b.title))
                at = to
            }
            if (at < end) add(out, Segment(at, end, b.process, null, b.title))
        }
        return out
    }

    private fun add(out: MutableList<Segment>, s: Segment) {
        if (s.endMs <= s.startMs) return
        val last = out.lastOrNull()
        if (last != null && last.endMs == s.startMs && last.process.equals(s.process, ignoreCase = true) && last.site == s.site) {
            out[out.size - 1] = last.copy(endMs = s.endMs)
        } else {
            out.add(s)
        }
    }

    /** Time per program, most first. A browser is one program whatever sites it showed. */
    fun programTotals(segments: List<Segment>): List<Total> = totals(segments) { programName(it.process) }

    /** Time per website, most first. Time in a browser without a known site is not listed here. */
    fun siteTotals(segments: List<Segment>): List<Total> = totals(segments.filter { it.site != null }) { it.site!! }

    /** Everything counted, in milliseconds. */
    fun totalMs(segments: List<Segment>): Long = segments.sumOf { it.durationMs }

    private fun totals(segments: List<Segment>, key: (Segment) -> String): List<Total> =
        segments.groupBy { key(it).lowercase() }
            .map { (_, list) -> Total(key(list.first()), list.sumOf { it.durationMs }) }
            .sortedWith(compareByDescending<Total> { it.ms }.thenBy { it.name.lowercase() })
}
