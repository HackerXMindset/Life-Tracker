package com.lifetracker.app.data.streak

import java.time.LocalDate
import java.time.LocalDateTime

/** What a Streak backup holds, in the parts this app uses. Nothing here touches the phone or the database. */
data class StreakData(
    val exportedAt: String,
    val habits: List<StreakHabit>,
    val categories: List<StreakCategory>,
    val notes: List<StreakNote>,
    val focus: List<StreakFocus>,
    val todos: List<StreakTodo>,
    val todoTags: List<StreakTodoTag>,
    /** Which of Streak's devices wrote the file (empty for a file made by hand). */
    val device: String = "",
    /** [StreakBackupWriter.KAIROS] when the file was written by Kairos on another device, empty for Streak's own. */
    val writer: String = "",
    /** In a Kairos file: when each habit's details (not its ticked days) were last changed, id to milliseconds. */
    val edited: Map<String, Long> = emptyMap(),
    /** What was deleted, id to milliseconds (Streak 2.4 and later). */
    val deleted: Map<String, Long> = emptyMap(),
    /** Habits whose progress was cleared, id to milliseconds (Streak 2.4 and later). */
    val cleared: Map<String, Long> = emptyMap(),
    /** When each habit or note was last changed in Streak, id to milliseconds (Streak 2.4 and later). */
    val changes: Map<String, Long> = emptyMap(),
    /** In a Kairos file: when each habit day was last ticked or un-ticked, habit id to date to milliseconds. */
    val dayTimes: Map<String, Map<LocalDate, Long>> = emptyMap(),
) {
    val isEmpty: Boolean
        get() = habits.isEmpty() && notes.isEmpty() && focus.isEmpty() && todos.isEmpty() && deleted.isEmpty() && cleared.isEmpty()
}

/** One day of a habit. [marks] are the times of every check (minutes of the day), as Streak keeps them; empty when none. */
data class StreakCompletion(val date: LocalDate, val count: Double, val minuteOfDay: Int?, val marks: List<Int> = emptyList(), val steps: List<String> = emptyList())

data class StreakHabit(
    val id: String,
    val name: String,
    val icon: String,
    val category: String,
    val color: Long,
    val order: Int,
    /** 0 = yes/no, 1 = relapse, 2 = counted amount. */
    val kind: Int,
    val quantKind: Int,
    val unitLabel: String,
    val target: Double,
    val step: Double,
    val anyAmount: Boolean,
    val startMinute: Int,
    val durationMinutes: Int,
    val createdOn: LocalDate?,
    val archived: Boolean,
    val completions: List<StreakCompletion>,
    /** The original record, without its completions. */
    val raw: String,
)

data class StreakCategory(val id: String, val name: String, val color: Long, val order: Int)

data class StreakNote(
    val id: String,
    val habitId: String,
    val date: LocalDate?,
    val type: Int,
    val text: String,
    val minutes: Int?,
    val createdAt: String,
)

data class StreakFocus(
    val id: String,
    val habitId: String,
    val targetMinutes: Int,
    val seconds: Int,
    val completed: Boolean,
    val startedAt: LocalDateTime,
    val label: String,
    val counted: Boolean = false,
)

data class StreakTodo(
    val id: String,
    val text: String,
    val done: Boolean,
    val date: LocalDate?,
    val minutes: Int?,
    val estimate: Int?,
    val priority: Int,
    val project: String,
    val createdAt: String,
    val doneAt: String?,
    val raw: String,
)

data class StreakTodoTag(val id: String, val name: String, val color: Long, val kind: String, val order: Int)
