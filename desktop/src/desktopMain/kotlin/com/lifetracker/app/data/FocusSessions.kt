package com.lifetracker.app.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** One kept stretch of focus (Habits H13). Never deleted. [counted] is set once its minutes were added to a time habit. */
@Entity(tableName = "focus_sessions")
data class FocusSessionEntity(
    @PrimaryKey val id: String,
    val habitId: String,
    val targetMinutes: Int,
    val seconds: Int,
    val completed: Boolean,
    val startedAtMs: Long,
    val counted: Boolean = false,
    val label: String = "",
)

@Dao
interface FocusDao {
    @Query("SELECT * FROM focus_sessions ORDER BY startedAtMs DESC")
    fun observeAll(): Flow<List<FocusSessionEntity>>

    @Query("SELECT * FROM focus_sessions ORDER BY startedAtMs")
    suspend fun all(): List<FocusSessionEntity>

    @Query("SELECT * FROM focus_sessions WHERE id = :id")
    suspend fun get(id: String): FocusSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(session: FocusSessionEntity)

    /** Adds the sessions that are not here yet; one already here is left as it is. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMissing(sessions: List<FocusSessionEntity>)

    @Query("SELECT DISTINCT label FROM focus_sessions WHERE habitId = :habitId AND label != '' ORDER BY startedAtMs DESC")
    suspend fun labelsOf(habitId: String): List<String>
}

fun FocusSessionData.toEntity(counted: Boolean = false) =
    FocusSessionEntity(id, habitId, targetMinutes, seconds, completed, startedAtMillis, counted, label)

fun FocusSessionEntity.toData() = FocusSessionData(id, habitId, targetMinutes, seconds, completed, startedAtMs, label)
