package com.lifetracker.app.timeline

import com.lifetracker.app.data.ActivityDao
import com.lifetracker.app.data.ProgramBlockEntity
import com.lifetracker.app.tracking.Block
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** Reads one day out of the PC database, with the block still going on added so "today" is up to the moment. */
class DayLoader(private val dao: ActivityDao, private val zone: ZoneId = ZoneId.systemDefault()) {
    suspend fun load(date: LocalDate, now: Block?): List<Segment> {
        val range = DayView.dayRange(date, zone)
        val from = range.first
        val to = range.last + 1
        val saved = dao.blocksBetween(from, to)
        // The open block may already be saved in part; DayView never counts the same moment twice.
        val live = now?.takeIf { it.endMs > from && it.startMs < to }
            ?.let { ProgramBlockEntity(startMs = it.startMs, endMs = it.endMs, process = it.process, title = it.title) }
        val blocks = if (live == null) saved else saved + live
        return DayView.segments(blocks, dao.visitsBetween(from, to), from, to)
    }
}

/** The words and small sums of the Timeline page, apart from the screen so they can be tested. */
object DayModel {
    private val LONG = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH)
    private val SHORT = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
    private val CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

    fun title(date: LocalDate, today: LocalDate): String = when (date) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> date.format(SHORT)
    }

    fun subtitle(date: LocalDate): String = date.format(LONG)

    fun clock(ms: Long, zone: ZoneId): String = Instant.ofEpochMilli(ms).atZone(zone).format(CLOCK)

    /** Monday to Sunday of the week [date] is in. */
    fun weekOf(date: LocalDate): List<LocalDate> {
        val monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return (0L..6L).map { monday.plusDays(it) }
    }

    /** [date] moved by days or months, never past [today]. */
    fun move(date: LocalDate, today: LocalDate, days: Long = 0, months: Long = 0): LocalDate {
        val moved = date.plusMonths(months).plusDays(days)
        return if (moved.isAfter(today)) today else moved
    }

    fun segmentAt(segments: List<Segment>, ms: Long): Segment? = segments.firstOrNull { ms >= it.startMs && ms < it.endMs }

    /** Where [ms] sits on a day's strip, 0 at its first moment to 1 at its last. */
    fun fraction(ms: Long, day: LongRange): Float =
        ((ms - day.first).toDouble() / (day.last - day.first + 1)).coerceIn(0.0, 1.0).toFloat()
}
