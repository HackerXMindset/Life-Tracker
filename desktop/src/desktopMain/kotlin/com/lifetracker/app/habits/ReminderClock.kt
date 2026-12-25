package com.lifetracker.app.habits

import com.lifetracker.app.data.HabitDao
import com.lifetracker.app.data.HabitEntity
import com.lifetracker.app.data.HabitPlan
import com.lifetracker.app.data.HabitReminders
import com.lifetracker.app.data.HabitStats
import java.time.LocalDate
import java.time.LocalDateTime

/** One notification to show. */
data class Nudge(val title: String, val text: String)

/**
 * Says which habit reminders have come due since it was last asked. When to ring is the phone's own rule ([HabitReminders]);
 * like the phone, a habit already done today stays quiet. Kairos has to be running: nothing wakes the PC for a reminder.
 */
class ReminderClock(private val dao: HabitDao, private val now: () -> LocalDateTime = LocalDateTime::now) {
    private var last: LocalDateTime = now()

    /** With [on] false nothing rings, and what passes meanwhile is not saved up for later. */
    suspend fun due(on: Boolean): List<Nudge> {
        val at = now()
        // After the PC has slept, only what was due in the last hour still rings.
        val from = maxOf(last, at.minusMinutes(LATE_MINUTES))
        last = at
        if (!on || !at.isAfter(from)) return emptyList()
        val habits = dao.allHabits().filter { it.deletedAt == 0L && !it.archived && HabitReminders.read(it.raw).isNotEmpty() }
        if (habits.isEmpty()) return emptyList()
        val byHabit = dao.allCompletions().groupBy { it.habitId }
        return habits.mapNotNull { habit -> nudge(habit, HabitRecord.of(habit, byHabit[habit.id].orEmpty(), at.toLocalDate()), from, at) }
    }

    /** At most one notification a habit, however many of its reminders came due together. */
    private fun nudge(habit: HabitEntity, record: HabitRecord, from: LocalDateTime, at: LocalDateTime): Nudge? {
        val rules = record.rules
        val today = at.toLocalDate()
        val anchor = runCatching { LocalDate.parse(habit.startedOn) }.getOrDefault(today)
        val rang = HabitReminders.read(habit.raw).firstOrNull { reminder ->
            val next = HabitReminders.next(
                reminder, from,
                habitDrives = HabitPlan.fromRaw(habit.raw).interval == HabitPlan.EVERY_X_DAYS,
                anchorFallback = anchor,
                habitRings = { day -> !rules.isOffDay(day) },
            )
            next != null && !next.isAfter(at)
        } ?: return null
        val done = habit.kind != HabitStats.KIND_RELAPSE && !rules.tracking && (rules.isCompleted(today) || rules.isCovered(today))
        if (done) return null
        val streak = rules.currentStreak()
        val words = rang.message.trim().ifEmpty { "Time for it." }
        return Nudge(habit.name, if (streak > 0) "$words Streak: $streak" else words)
    }

    private companion object {
        const val LATE_MINUTES = 60L
    }
}
