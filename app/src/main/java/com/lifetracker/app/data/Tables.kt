package com.lifetracker.app.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/*
 * Tables added in database version 2 (habits, to-dos, notes).
 *
 * Dates are stored as ISO text ("2026-10-04") so they sort and compare
 * correctly. Each table that comes from Streak keeps a `raw` copy of the
 * original record, so fields the app does not use yet can be used later
 * without asking you to import again.
 *
 * IMPORTANT: if any column here changes, the database version must go up and a
 * Migration must be added. See MIGRATION_1_2 in Database.kt for the pattern.
 */

/** A habit. `kind`: 0 = yes/no, 1 = "relapse" (counts days without), 2 = counted amount. */
@Entity(tableName = "habits")
data class HabitEntity(
    @PrimaryKey val id: String,
    val name: String,
    val icon: String,
    val category: String,
    val color: Long,
    val kind: Int,
    val quantKind: Int,
    val unitLabel: String,
    val target: Double,
    val step: Double,
    val anyAmount: Boolean,
    val startMinute: Int,
    val durationMinutes: Int,
    val startedOn: String,
    val archived: Boolean,
    val sortOrder: Int,
    val raw: String,
    /** When the habit was deleted (milliseconds), or 0. A deleted habit is hidden and kept; it can be restored. */
    val deletedAt: Long = 0L,
    /** When "clear all progress" was used (milliseconds), or 0. Only days after that day count; nothing is erased. */
    val clearedAt: Long = 0L,
)

/** One day's record for one habit. For a "relapse" habit, a row means a relapse happened that day. */
@Entity(
    tableName = "habit_completions",
    primaryKeys = ["habitId", "date"],
    indices = [Index("date")],
)
data class CompletionEntity(
    val habitId: String,
    val date: String,
    val count: Double,
    /** The time of the last check, as minutes of the day. */
    val minuteOfDay: Int?,
    /** The time of every check that day, as minutes of the day, in order ("480,615,1300"). Empty when no time is known. */
    val marks: String = "",
    /** For a checklist habit: the ids of the steps ticked that day ("a,b"). Empty for other habits. */
    val steps: String = "",
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val color: Long,
    val sortOrder: Int,
)

@Entity(tableName = "todo_tags")
data class TodoTagEntity(
    @PrimaryKey val id: String,
    val name: String,
    val color: Long,
    val kind: String,
    val sortOrder: Int,
)

/** A to-do. It appears on the Timeline only when it has a [date]; [minutes] is the time of day, [estimate] its length in minutes. */
@Entity(tableName = "todos", indices = [Index("date")])
data class TodoEntity(
    @PrimaryKey val id: String,
    val text: String,
    val done: Boolean,
    val date: String?,
    val minutes: Int?,
    val estimate: Int?,
    val priority: Int,
    val project: String,
    val createdAt: String,
    val doneAt: String?,
    val raw: String,
)

/** A note on a day. `type`: 0 = note, 1 = planned, 2 = completed. */
@Entity(tableName = "notes", indices = [Index("date")])
data class NoteEntity(
    @PrimaryKey val id: String,
    val habitId: String,
    val date: String,
    val type: Int,
    val text: String,
    val minutes: Int?,
    val createdAt: String,
    /** When the note was deleted (milliseconds), or 0. A deleted note is hidden and kept; it can be restored. */
    val deletedAt: Long = 0L,
)

/**
 * Remembers which outside items (such as Streak focus sessions) were already
 * turned into Timeline entries, so importing again never makes duplicates and
 * never brings back an entry you deleted.
 */
@Entity(tableName = "imported_items", primaryKeys = ["source", "sourceId"])
data class ImportedItemEntity(
    val source: String,
    val sourceId: String,
    val entryId: Long,
)

@Dao
interface HabitDao {
    @Query("SELECT * FROM habits WHERE deletedAt = 0 ORDER BY sortOrder, name")
    fun observeHabits(): Flow<List<HabitEntity>>

    @Query("SELECT * FROM habits WHERE deletedAt > 0 ORDER BY deletedAt DESC")
    fun observeDeletedHabits(): Flow<List<HabitEntity>>

    /** Hides a habit (or, with 0, shows it again). Nothing it recorded is touched. */
    @Query("UPDATE habits SET deletedAt = :at WHERE id = :id")
    suspend fun setHabitDeleted(id: String, at: Long)

    /** "Clear all progress": only days after that day count. No day is erased. */
    @Query("UPDATE habits SET clearedAt = :at WHERE id = :id")
    suspend fun setHabitCleared(id: String, at: Long)

    @Query("SELECT * FROM habit_completions")
    fun observeCompletions(): Flow<List<CompletionEntity>>

    @Query("SELECT * FROM habits")
    suspend fun allHabits(): List<HabitEntity>

    @Query("SELECT * FROM habit_completions")
    suspend fun allCompletions(): List<CompletionEntity>

    @Query("SELECT * FROM habit_completions WHERE habitId = :habitId")
    suspend fun completionsOf(habitId: String): List<CompletionEntity>

    @Query("SELECT * FROM categories")
    suspend fun allCategories(): List<CategoryEntity>

    @Query("SELECT * FROM categories ORDER BY sortOrder, name")
    fun observeCategories(): Flow<List<CategoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHabits(habits: List<HabitEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHabit(habit: HabitEntity)

    @Query("SELECT * FROM habits WHERE id = :id")
    suspend fun habit(id: String): HabitEntity?

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM habits")
    suspend fun maxHabitOrder(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCompletion(completion: CompletionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCompletions(completions: List<CompletionEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategories(categories: List<CategoryEntity>)

    @Query("DELETE FROM habit_completions WHERE habitId = :habitId AND date = :date")
    suspend fun deleteCompletion(habitId: String, date: String)

    @Query("SELECT * FROM habit_completions WHERE habitId = :habitId AND date = :date")
    suspend fun completion(habitId: String, date: String): CompletionEntity?

    @Query("DELETE FROM habits")
    suspend fun deleteAllHabits()

    @Query("DELETE FROM habit_completions")
    suspend fun deleteAllCompletions()

    @Query("DELETE FROM categories")
    suspend fun deleteAllCategories()
}

@Dao
interface PlanDao {
    @Query("SELECT * FROM todos WHERE date = :date ORDER BY minutes IS NULL, minutes, createdAt")
    fun todosOn(date: String): Flow<List<TodoEntity>>

    @Query("SELECT * FROM notes WHERE date = :date AND deletedAt = 0 ORDER BY minutes IS NULL, minutes, createdAt")
    fun notesOn(date: String): Flow<List<NoteEntity>>

    @Query("SELECT DISTINCT date FROM todos WHERE date IS NOT NULL")
    fun datesWithTodos(): Flow<List<String>>

    @Query("SELECT DISTINCT date FROM notes WHERE date != '' AND deletedAt = 0")
    fun datesWithNotes(): Flow<List<String>>

    @Query("SELECT * FROM todo_tags")
    fun observeTodoTags(): Flow<List<TodoTagEntity>>

    @Query("SELECT * FROM todos")
    suspend fun allTodos(): List<TodoEntity>

    @Query("SELECT * FROM todo_tags")
    suspend fun allTodoTags(): List<TodoTagEntity>

    @Query("SELECT * FROM notes")
    suspend fun allNotes(): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE deletedAt = 0")
    fun observeNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE deletedAt > 0 ORDER BY deletedAt DESC")
    fun observeDeletedNotes(): Flow<List<NoteEntity>>

    /** Hides a note (or, with 0, shows it again). The text stays stored. */
    @Query("UPDATE notes SET deletedAt = :at WHERE id = :id")
    suspend fun setNoteDeleted(id: String, at: Long)

    /** A deleted habit takes its notes with it, all at the same time, so restoring the habit can bring back exactly those. */
    @Query("UPDATE notes SET deletedAt = :at WHERE habitId = :habitId AND deletedAt = 0")
    suspend fun deleteNotesOfHabit(habitId: String, at: Long)

    @Query("UPDATE notes SET deletedAt = 0 WHERE habitId = :habitId AND deletedAt = :at")
    suspend fun restoreNotesOfHabit(habitId: String, at: Long)

    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun note(id: String): NoteEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNote(note: NoteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTodos(todos: List<TodoEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTodoTags(tags: List<TodoTagEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNotes(notes: List<NoteEntity>)

    @Query("UPDATE todos SET done = :done, doneAt = :doneAt WHERE id = :id")
    suspend fun setTodoDone(id: String, done: Boolean, doneAt: String?)

    @Query("DELETE FROM todos WHERE id = :id")
    suspend fun deleteTodo(id: String)

    @Query("DELETE FROM todos")
    suspend fun deleteAllTodos()

    @Query("DELETE FROM todo_tags")
    suspend fun deleteAllTodoTags()

    @Query("DELETE FROM notes")
    suspend fun deleteAllNotes()
}

@Dao
interface ImportDao {
    @Query("SELECT * FROM imported_items")
    suspend fun all(): List<ImportedItemEntity>

    @Query("SELECT sourceId FROM imported_items WHERE source = :source")
    suspend fun sourceIds(source: String): List<String>

    @Query("SELECT entryId FROM imported_items WHERE source = :source")
    suspend fun entryIds(source: String): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<ImportedItemEntity>)

    @Query("DELETE FROM imported_items")
    suspend fun deleteAll()

    /** For a file import that keeps the time of its run in [ImportedItemEntity.entryId], so the run can be taken back. */
    @Query("SELECT sourceId FROM imported_items WHERE source = :source AND entryId = :run")
    suspend fun sourceIdsForRun(source: String, run: Long): List<String>

    @Query("DELETE FROM imported_items WHERE source = :source AND entryId = :run")
    suspend fun deleteForRun(source: String, run: Long)
}
