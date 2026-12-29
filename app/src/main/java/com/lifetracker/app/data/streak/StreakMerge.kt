package com.lifetracker.app.data.streak

import com.lifetracker.app.data.CompletionEntity
import com.lifetracker.app.data.HabitEntity
import com.lifetracker.app.data.HabitSteps
import com.lifetracker.app.data.HabitTicks
import com.lifetracker.app.data.HabitTombstones
import java.security.MessageDigest

/**
 * What a Streak backup file says about deleting, bringing back and clearing (Habits H6c), worked out from the file and
 * from what this app already has, free of Android so it can be tested. Nothing here erases anything: a deleted habit or
 * note is hidden with the time, and can be restored.
 */
object StreakMerge {
    /**
     * The day to write when Streak's copy of a day meets this app's ([old], null if there is none), or null to leave this
     * app's day as it is. The bigger amount wins, and the times come with it (this side's stay if Streak had none). With
     * the same amount, Streak's times are taken only when this side has none.
     */
    fun day(old: CompletionEntity?, habitId: String, c: StreakCompletion): CompletionEntity? {
        val key = c.date.toString()
        val steps = HabitSteps.join(c.steps)
        if (old == null) return CompletionEntity(habitId, key, c.count, c.minuteOfDay, HabitTicks.join(c.marks), steps)
        if (c.count > old.count) {
            return CompletionEntity(
                habitId, key, c.count, c.minuteOfDay ?: old.minuteOfDay,
                if (c.marks.isNotEmpty()) HabitTicks.join(c.marks) else old.marks,
                if (c.steps.isNotEmpty()) steps else old.steps,
            )
        }
        // The same amount, and only Streak knows the times or the ticked steps: take them.
        if (c.count == old.count && ((old.marks.isEmpty() && c.marks.isNotEmpty()) || (old.steps.isEmpty() && c.steps.isNotEmpty()))) {
            return CompletionEntity(
                habitId, key, old.count, c.minuteOfDay ?: old.minuteOfDay,
                if (old.marks.isEmpty() && c.marks.isNotEmpty()) HabitTicks.join(c.marks) else old.marks,
                if (old.steps.isEmpty()) steps else old.steps,
            )
        }
        return null
    }

    /**
     * The stamp of something nobody has changed since syncing was switched on. It is only taken by a device that does
     * not have the item at all.
     */
    const val BASELINE = 1L

    /**
     * Whether the details of a habit or note in a Kairos file should be written here: it is new here, or it was changed
     * there ([theirs]) after the last change made here ([mine]).
     */
    fun takes(known: Boolean, theirs: Long?, mine: Long?): Boolean = !known || (theirs ?: 0L) > maxOf(mine ?: 0L, BASELINE)

    /** What a habit looks like apart from its ticked days and whether it is deleted: what "the newer change wins" is about. */
    fun details(habit: HabitEntity): String =
        MessageDigest.getInstance("SHA-256").digest(habit.copy(deletedAt = 0L, clearedAt = 0L).toString().toByteArray())
            .joinToString("") { "%02x".format(it) }

    /**
     * Moves [edited] on for every habit whose details are not what [marks] last saw. Ticking a day is not an edit, so it
     * never makes an old name or schedule win over a newer one from another device.
     */
    fun noteEdits(habits: List<HabitEntity>, marks: MutableMap<String, String>, edited: MutableMap<String, Long>, at: (String) -> Long) {
        for (habit in habits) {
            val mark = details(habit)
            if (marks[habit.id] == mark) continue
            edited[habit.id] = maxOf(edited[habit.id] ?: 0L, at(habit.id))
            marks[habit.id] = mark
        }
    }

    class LocalHabit(val id: String, val deletedAt: Long, val clearedAt: Long)

    class LocalNote(val id: String, val habitId: String, val deletedAt: Long)

    class Plan(
        /** Habits to hide, id to time. Their notes are in [hideNotes] with the same time. */
        val hideHabits: Map<String, Long>,
        val hideNotes: Map<String, Long>,
        /** Habits and notes that Streak changed after they were deleted here: show them again. */
        val showHabits: Set<String>,
        val showNotes: Set<String>,
        /** New "cleared at" times, habit id to time. */
        val clears: Map<String, Long>,
        /** Deletions to remember (so an older file cannot bring the item back), id to time. */
        val remember: Map<String, Long>,
    ) {
        val isEmpty: Boolean
            get() = hideHabits.isEmpty() && hideNotes.isEmpty() && showHabits.isEmpty() && showNotes.isEmpty() && clears.isEmpty()
    }

    /**
     * [deleted], [cleared] and [changes] are the three lists in Streak's file, [fileHabitIds] and [fileNoteIds] the habits
     * and notes it holds. [state] is what this app remembers having changed and deleted.
     */
    fun plan(
        deleted: Map<String, Long>,
        cleared: Map<String, Long>,
        changes: Map<String, Long>,
        fileHabitIds: Set<String>,
        fileNoteIds: Set<String>,
        habits: List<LocalHabit>,
        notes: List<LocalNote>,
        state: HabitTombstones.State,
    ): Plan {
        val habitById = habits.associateBy { it.id }
        val noteById = notes.associateBy { it.id }
        val hideHabits = LinkedHashMap<String, Long>()
        val hideNotes = LinkedHashMap<String, Long>()
        val remember = LinkedHashMap<String, Long>()

        for ((id, at) in deleted) {
            if (!HabitTombstones.shouldApply(at, state.changes[id], state.deleted[id])) continue
            remember[id] = at
            val habit = habitById[id]
            val note = noteById[id]
            if (habit != null && habit.deletedAt == 0L) {
                hideHabits[id] = at
                for (n in notes) if (n.habitId == id && n.deletedAt == 0L) hideNotes[n.id] = at
            } else if (note != null && note.deletedAt == 0L) {
                hideNotes[id] = at
            }
        }

        // Something that is deleted here but was changed in Streak after the deletion (and not deleted again there) comes back.
        val showHabits = LinkedHashSet<String>()
        val showNotes = LinkedHashSet<String>()
        fun comes(id: String, since: Long): Boolean {
            val theirs = changes[id] ?: return false
            val theirDeletion = deleted[id]
            return theirs > since && (theirDeletion == null || theirs > theirDeletion)
        }
        for (habit in habits) {
            if (habit.deletedAt == 0L || habit.id !in fileHabitIds || habit.id in hideHabits) continue
            if (comes(habit.id, maxOf(habit.deletedAt, state.deleted[habit.id] ?: 0L))) showHabits += habit.id
        }
        for (note in notes) {
            if (note.deletedAt == 0L || note.id !in fileNoteIds || note.id in hideNotes) continue
            // A note deleted together with its habit comes back with the habit, not on its own.
            if (note.habitId in habitById && habitById.getValue(note.habitId).deletedAt != 0L && note.habitId !in showHabits) continue
            if (comes(note.id, maxOf(note.deletedAt, state.deleted[note.id] ?: 0L))) showNotes += note.id
        }
        for (habitId in showHabits) {
            for (n in notes) if (n.habitId == habitId && n.deletedAt == habitById.getValue(habitId).deletedAt) showNotes += n.id
        }

        val clears = LinkedHashMap<String, Long>()
        for ((id, at) in cleared) {
            val habit = habitById[id] ?: continue
            if (at > habit.clearedAt) clears[id] = at
        }
        return Plan(hideHabits, hideNotes, showHabits, showNotes, clears, remember)
    }
}
