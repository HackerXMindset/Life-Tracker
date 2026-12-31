package com.lifetracker.app.data.streak

import com.lifetracker.app.data.CompletionEntity
import com.lifetracker.app.data.HabitSteps
import com.lifetracker.app.data.HabitTicks
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject

/**
 * When each habit day last changed on this device, so that un-ticking a day travels between Kairos on the phone and on
 * the PC. Without it a day could only be added or raised: the other device's older tick would bring it straight back.
 * Days nobody has changed since this began are stamped [StreakMerge.BASELINE] and merge the old way.
 */
class HabitDayMarks {
    /** [hash] is what the day said, or null when it was un-ticked. */
    class Mark(var time: Long, var hash: String?)

    private val marks = LinkedHashMap<String, Mark>()

    /** False until the days here have been looked at once. */
    var started = false
        private set

    /** Days to write and, by habit and date, days to remove, after reading another device's file. */
    class Changes(val write: List<CompletionEntity>, val remove: List<Pair<String, String>>)

    private fun key(habitId: String, date: String) = "$habitId|$date"
    private fun hash(c: CompletionEntity) = "${c.count}|${c.marks}|${c.steps}"

    /** Stamps what differs in [days] (all of them) since the last look. [at] gives the time of a habit's last change. */
    fun notice(days: List<CompletionEntity>, at: (String) -> Long) {
        val seen = HashSet<String>()
        for (c in days) {
            val key = key(c.habitId, c.date)
            seen += key
            val mark = marks[key]
            val hash = hash(c)
            if (mark == null) {
                marks[key] = Mark(if (started) at(c.habitId) else StreakMerge.BASELINE, hash)
            } else if (mark.hash != hash) {
                mark.time = maxOf(at(c.habitId), mark.time + 1)
                mark.hash = hash
            }
        }
        for ((key, mark) in marks) {
            if (mark.hash == null || key in seen) continue
            mark.time = maxOf(at(key.substringBeforeLast('|')), mark.time + 1)
            mark.hash = null
        }
        started = true
    }

    /** [days] were just brought in from a backup: not a change made here, and what is missing was not un-ticked here. */
    fun accept(days: List<CompletionEntity>) {
        val seen = HashSet<String>()
        for (c in days) {
            val key = key(c.habitId, c.date)
            seen += key
            val hash = hash(c)
            if (marks[key]?.hash != hash) marks[key] = Mark(StreakMerge.BASELINE, hash)
        }
        marks.entries.removeAll { it.value.hash != null && it.key !in seen }
    }

    /** What to send, habit id to date to time: only days changed since this began. */
    fun times(): Map<String, Map<LocalDate, Long>> {
        val out = LinkedHashMap<String, LinkedHashMap<LocalDate, Long>>()
        for ((key, mark) in marks) {
            if (mark.time <= StreakMerge.BASELINE) continue
            val date = runCatching { LocalDate.parse(key.substringAfterLast('|')) }.getOrNull() ?: continue
            out.getOrPut(key.substringBeforeLast('|')) { LinkedHashMap() }[date] = mark.time
        }
        return out
    }

    /**
     * Another Kairos's days of one habit ([theirs]) and when it changed them ([theirTimes]), against the days here
     * ([mine], by ISO date). Call [notice] first. The newer change to a day wins, un-ticking included.
     */
    fun merge(habitId: String, theirs: List<StreakCompletion>, theirTimes: Map<LocalDate, Long>, mine: Map<String, CompletionEntity>): Changes {
        val write = ArrayList<CompletionEntity>()
        val remove = ArrayList<Pair<String, String>>()
        val byDate = theirs.associateBy { it.date }
        for (date in byDate.keys + theirTimes.keys) {
            val day = date.toString()
            val key = key(habitId, day)
            val theirTime = theirTimes[date] ?: 0L
            val myTime = marks[key]?.time ?: 0L
            val c = byDate[date]
            if (theirTime > StreakMerge.BASELINE) {
                if (theirTime <= myTime) continue
                if (c == null) {
                    if (day in mine) remove += habitId to day
                    marks[key] = Mark(theirTime, null)
                } else {
                    val row = CompletionEntity(habitId, day, c.count, c.minuteOfDay, HabitTicks.join(c.marks), HabitSteps.join(c.steps))
                    write += row
                    marks[key] = Mark(theirTime, hash(row))
                }
            } else if (c != null && myTime <= StreakMerge.BASELINE) {
                // Nobody has changed this day since stamps began: the bigger amount wins, as before.
                val row = StreakMerge.day(mine[day], habitId, c) ?: continue
                write += row
                marks[key] = Mark(StreakMerge.BASELINE, hash(row))
            }
        }
        return Changes(write, remove)
    }

    fun toText(): String {
        val o = JSONObject()
        for ((key, m) in marks) o.put(key, JSONArray().put(m.time).put(m.hash ?: ""))
        return JSONObject().put("started", started).put("days", o).toString()
    }

    companion object {
        /** Losing the file is safe: nothing is then taken to have been un-ticked. */
        fun parse(text: String?): HabitDayMarks {
            val out = HabitDayMarks()
            if (text == null) return out
            runCatching {
                val root = JSONObject(text)
                val days = root.getJSONObject("days")
                for (key in days.keys().asSequence().toList()) {
                    val a = days.getJSONArray(key)
                    out.marks[key] = Mark(a.getLong(0), a.getString(1).ifEmpty { null })
                }
                out.started = root.optBoolean("started")
            }.onFailure { out.marks.clear() }
            return out
        }
    }
}
