package com.lifetracker.app.browser

import com.lifetracker.app.timeline.DayEdit
import com.lifetracker.app.timeline.DayView
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** One day of the browser's own history. [browsersFound] is false when there was no history file to look in. */
data class Pages(val visits: List<HistoryVisit>, val browsersFound: Boolean)

/** The backup route's day view: read when asked for, shown, and never saved. */
object PageHistory {
    const val SHOWN = 200

    fun forDay(date: LocalDate, zone: ZoneId = ZoneId.systemDefault(), files: List<File> = BraveHistory.findHistoryFiles()): Pages {
        val range = DayView.dayRange(date, zone)
        val visits = files.flatMap { BraveHistory.readVisits(it, range.first) }
            .filter { it.timeMs in range }
            .sortedBy { it.timeMs }
        return Pages(visits, files.isNotEmpty())
    }

    /** Without the moments inside a period hidden on the Timeline. */
    fun visible(visits: List<HistoryVisit>, edits: List<DayEdit>): List<HistoryVisit> {
        val hidden = edits.filter { it.kind == DayEdit.Kind.Hide }
        return visits.filter { v -> hidden.none { v.timeMs >= it.startMs && v.timeMs < it.endMs } }
    }
}
