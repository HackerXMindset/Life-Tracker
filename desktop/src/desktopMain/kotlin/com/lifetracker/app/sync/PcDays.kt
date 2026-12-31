package com.lifetracker.app.sync

import com.lifetracker.app.data.DayFiles
import com.lifetracker.app.data.DayOutbox
import com.lifetracker.app.data.DayRow
import com.lifetracker.app.data.DeviceDay
import com.lifetracker.app.data.FocusSessionData
import com.lifetracker.app.timeline.Categories
import com.lifetracker.app.timeline.CategoryRules
import com.lifetracker.app.timeline.Segment
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** A day on this computer as the phone shows it. */
object PcDays {
    /** Pieces of the same program or site this close together are one row. */
    private const val SAME_MS = 60_000L
    private const val TITLE_LENGTH = 80

    private class Run(val startMs: Long, var endMs: Long, var usedMs: Long, val kind: String, val name: String, val category: String?) {
        var longestMs = 0L
        var title: String? = null
    }

    /** [segments] are the day's, with the person's changes already laid over them. */
    fun build(date: LocalDate, segments: List<Segment>, rules: CategoryRules, focus: List<FocusSessionData>): DeviceDay {
        val runs = ArrayList<Run>()
        for (s in segments.sortedBy { it.startMs }) {
            val kind = if (s.site != null) "site" else "program"
            val category = rules.of(s).takeIf { it != Categories.NOT_SORTED }?.name
            val last = runs.lastOrNull()
            val run = if (last != null && last.kind == kind && last.name == s.name && last.category == category && s.startMs - last.endMs <= SAME_MS) {
                last
            } else {
                Run(s.startMs, s.endMs, 0, kind, s.name, category).also { runs += it }
            }
            run.endMs = maxOf(run.endMs, s.endMs)
            run.usedMs += s.durationMs
            if (s.durationMs > run.longestMs) {
                run.longestMs = s.durationMs
                run.title = s.title
            }
        }
        // Flickers under a minute count in the total but would bury the list.
        val rows = runs.filter { it.usedMs >= SAME_MS }.map { r ->
            val about = listOfNotNull(r.category, r.title?.trim()?.take(TITLE_LENGTH)?.takeIf { it.isNotEmpty() })
            DayRow(r.startMs, r.endMs, r.kind, r.name, about.joinToString(" · "))
        } + focus.map {
            DayRow(it.startedAtMillis, it.startedAtMillis + it.seconds * 1000L, "focus", it.label.ifBlank { "Focus session" }, "${it.seconds / 60} min")
        }
        val minutes = (segments.sumOf { it.durationMs } / 60_000L).toInt()
        val byActivity = segments.groupBy { rules.of(it) }
            .filterKeys { it != Categories.NOT_SORTED }
            .map { (category, list) -> category.id to (list.sumOf { it.durationMs } / 60_000L).toInt() }
            .filter { it.second > 0 }
            .toMap()
        return DeviceDay(date.toString(), 0, minutes, rows.sortedWith(compareBy({ it.startMs }, { it.endMs }, { it.title })), byActivity)
    }
}

/** Puts this computer's days in the shared folder. What was last sent is remembered in `pc-days-sent.json`. */
class PcDaysSend(dir: File) {
    private val outbox = DayOutbox(File(dir, "pc-days-sent.json"), DayFiles.PC)

    /** True when a new file went out. [signature] changes when the person's changes or categories do. */
    suspend fun send(folder: File, today: LocalDate, signature: String, day: suspend (LocalDate) -> DeviceDay): Boolean {
        val ready = outbox.prepare(today, LocalDateTime.now().format(STAMP), signature, day)
        fun own() = folder.listFiles().orEmpty().filter { it.isFile && DayFiles.PC.deviceOf(it.name) == ready.device }
        val write = ready.changed || own().isEmpty()
        if (write) {
            val part = File(folder, "${ready.name}.part")
            part.writeText(ready.text)
            Files.move(part.toPath(), File(folder, ready.name).toPath(), StandardCopyOption.REPLACE_EXISTING)
            own().sortedByDescending { it.name }.drop(1).forEach { it.delete() }
        }
        outbox.done(ready)
        return write
    }

    /** Records were deleted here: the phone must drop them too. */
    fun erased(first: LocalDate, last: LocalDate) = outbox.deleted(first, last)

    private companion object {
        val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS")
    }
}
