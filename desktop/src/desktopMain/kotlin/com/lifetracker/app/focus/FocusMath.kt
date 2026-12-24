package com.lifetracker.app.focus

import com.lifetracker.app.timeline.CategoryRules
import com.lifetracker.app.timeline.Segment
import com.lifetracker.app.timeline.StatsMath
import com.lifetracker.app.timeline.Total

/** What was in front while the timer ran. */
data class FocusReport(
    val totalMs: Long,
    val focusMs: Long,
    val distractionMs: Long,
    /** Recorded, but neither: not sorted yet. */
    val otherMs: Long,
    /** Nothing recorded: away from the computer, locked, paused tracking, or Kairos was closed. */
    val awayMs: Long,
    val distractions: List<Total>,
    /** How many separate times something distracting came to the front. */
    val visits: Int,
)

object FocusMath {
    /** The leisure categories. What has no category is shown apart, not blamed. */
    val DISTRACTING = setOf("Shows", "Friends", "Shopping", "Screen")

    /** [segments] is the record of the days the [spans] touch, in any order. */
    fun report(spans: List<Span>, segments: List<Segment>, rules: CategoryRules): FocusReport {
        var focus = 0L
        var other = 0L
        var visits = 0
        var wasDistracted = false
        val distracting = ArrayList<Segment>()
        val ordered = segments.sortedBy { it.startMs }
        for (span in spans.sortedBy { it.startMs }) {
            for (s in ordered) {
                val from = maxOf(s.startMs, span.startMs)
                val to = minOf(s.endMs, span.endMs)
                if (to <= from) continue
                val category = rules.of(s).id
                val isDistraction = category in DISTRACTING
                if (isDistraction) {
                    distracting += s.copy(startMs = from, endMs = to)
                    if (!wasDistracted) visits++
                } else if (category in StatsMath.FOCUS) {
                    focus += to - from
                } else {
                    other += to - from
                }
                wasDistracted = isDistraction
            }
        }
        val total = spans.sumOf { it.endMs - it.startMs }
        val distraction = distracting.sumOf { it.durationMs }
        val names = distracting.groupBy { it.name.lowercase() }
            .map { (_, list) -> Total(list.first().name, list.sumOf { it.durationMs }) }
            .sortedByDescending { it.ms }
        return FocusReport(total, focus, distraction, other, (total - focus - other - distraction).coerceAtLeast(0), names, visits)
    }
}
