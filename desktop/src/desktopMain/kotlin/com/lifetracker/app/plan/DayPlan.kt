package com.lifetracker.app.plan

import com.lifetracker.app.data.ActivityTypeDao
import com.lifetracker.app.data.EntryDao
import com.lifetracker.app.data.EntryEntity
import com.lifetracker.app.data.HabitNotes
import com.lifetracker.app.data.NoteEntity
import com.lifetracker.app.data.PlanDao
import com.lifetracker.app.data.TodoEntity
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** The log entry as typed, before it is checked. */
data class EntryDraft(val from: String = "", val to: String = "", val category: String = "", val title: String = "", val note: String = "")

/** One day of what the person wrote, and on today also the to-dos waiting before and after it. */
data class PlannedDay(
    val date: LocalDate,
    val entries: List<EntryEntity>,
    val todos: List<TodoEntity>,
    val notes: List<NoteEntity>,
    val leftOver: List<TodoEntity> = emptyList(),
    val comingUp: List<TodoEntity> = emptyList(),
    /** What time can be logged under, archived ones included so that old entries keep their look. */
    val activities: List<Activity> = Activities.ALL,
)

/** The manual Timeline log, to-dos and notes of the PC, kept the way the phone keeps them. */
class DayPlan(
    private val entries: EntryDao,
    private val plan: PlanDao,
    private val now: () -> LocalDateTime = LocalDateTime::now,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    private val activities: ActivityTypeDao? = null,
) {
    /** The day, again after every change. */
    fun watch(date: LocalDate): Flow<PlannedDay> {
        val day = date.toString()
        val days = combine(entries.forDate(day), plan.todosOn(day), plan.notesOn(day)) { e, t, n ->
            if (date != now().toLocalDate()) {
                PlannedDay(date, e, t, n)
            } else {
                val open = plan.allTodos().filter { !it.done && it.date != null }.sortedWith(compareBy({ it.date }, { it.createdAt }))
                PlannedDay(date, e, t, n, leftOver = open.filter { it.date!! < day }, comingUp = open.filter { it.date!! > day })
            }
        }
        return if (activities == null) days else combine(days, activities.observeAll()) { d, rows -> d.copy(activities = Activities.from(rows)) }
    }

    /** The entry a draft stands for, or what is wrong with it. */
    class Checked(val entry: EntryEntity?, val problem: String?)

    fun check(date: LocalDate, draft: EntryDraft, editing: EntryEntity? = null): Checked {
        fun problem(text: String) = Checked(null, text)
        val start = ClockText.parse(draft.from) ?: return problem("Write the start time, such as 9:30 or 21:00.")
        val end = if (draft.to.isBlank()) null else ClockText.parse(draft.to) ?: return problem("The end time is not a time. Leave it empty for a single moment.")
        if (draft.category.isEmpty()) return problem("Pick an activity first.")
        if (draft.title.isBlank()) return problem("Give it a short name.")
        if (end != null && end <= start) return problem("End time must be after the start time. Over midnight, add one on each day.")
        return Checked(
            EntryEntity(
                id = editing?.id ?: 0,
                date = editing?.date ?: date.toString(),
                startMinute = start,
                endMinute = end,
                category = draft.category,
                title = draft.title.trim(),
                note = draft.note.trim(),
            ),
            null,
        )
    }

    /** Adds an entry, or changes [editing]. Returns what is wrong with the draft, or null when it was saved. */
    suspend fun saveEntry(date: LocalDate, draft: EntryDraft, editing: EntryEntity? = null): String? {
        val checked = check(date, draft, editing)
        val entry = checked.entry ?: return checked.problem
        if (editing == null) entries.insert(entry) else entries.update(entry)
        return null
    }

    suspend fun removeEntry(entry: EntryEntity) = entries.deleteById(entry.id)

    suspend fun restoreEntry(entry: EntryEntity) {
        entries.insert(entry)
    }

    /** A new to-do on [date]. [at] is an optional time. Returns what is wrong, or null when it was added. */
    suspend fun addTodo(date: LocalDate, text: String, at: String = ""): String? {
        if (text.isBlank()) return "Write what there is to do."
        val minutes = if (at.isBlank()) null else ClockText.parse(at) ?: return "That is not a time. Leave it empty if there is none."
        plan.upsertTodos(listOf(newTodo(date, text, minutes)))
        return null
    }

    fun newTodo(date: LocalDate, text: String, minutes: Int?): TodoEntity = TodoEntity(
        id = newId(), text = text.trim(), done = false, date = date.toString(), minutes = minutes, estimate = null,
        priority = 0, project = "", createdAt = stamp(), doneAt = null, raw = "{}",
    )

    suspend fun tick(todo: TodoEntity) = plan.setTodoDone(todo.id, !todo.done, if (todo.done) null else stamp())

    suspend fun moveTodo(todo: TodoEntity, date: LocalDate) = plan.upsertTodos(listOf(todo.copy(date = date.toString())))

    suspend fun removeTodo(todo: TodoEntity) = plan.deleteTodo(todo.id)

    suspend fun restoreTodo(todo: TodoEntity) = plan.upsertTodos(listOf(todo))

    /** Returns false when there was nothing to add. */
    suspend fun addNote(date: LocalDate, text: String): Boolean = writeNote(date, text) != null

    /** The note that was saved, or null when there was nothing to save. */
    suspend fun writeNote(date: LocalDate, text: String): NoteEntity? {
        val note = HabitNotes.create(newId(), "", date, text, now()) ?: return null
        plan.upsertNote(note)
        return note
    }

    /** Hidden, not destroyed, as on the phone, so it can come back. */
    suspend fun removeNote(note: NoteEntity) = plan.setNoteDeleted(note.id, now().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())

    suspend fun restoreNote(note: NoteEntity) = plan.setNoteDeleted(note.id, 0)

    private fun stamp(): String = now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
}
