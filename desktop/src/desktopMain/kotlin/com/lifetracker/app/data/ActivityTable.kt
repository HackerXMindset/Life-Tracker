package com.lifetracker.app.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/* The activities table, apart from the defaults so that the Windows app can hold the same one. */

/**
 * One kind of activity. [color] is an ARGB value. [goalMinutes] is 0 for no goal;
 * [goalKind] says whether the goal is a minimum to reach or a limit to stay under.
 * Archived activities no longer appear when logging, but old entries keep their look.
 */
@Entity(tableName = "activity_types")
data class ActivityTypeEntity(
    @PrimaryKey val id: String,
    val name: String,
    val color: Long,
    val goalMinutes: Int,
    val goalKind: Int,
    val archived: Boolean,
    val sortOrder: Int,
    /** A picture name or emoji (see IconCatalog); empty for none. Added in database version 19. */
    val icon: String = "",
) {
    companion object {
        const val GOAL_AT_LEAST = 0
        const val GOAL_AT_MOST = 1
    }
}

@Dao
interface ActivityTypeDao {
    @Query("SELECT * FROM activity_types ORDER BY sortOrder, name")
    fun observeAll(): Flow<List<ActivityTypeEntity>>

    @Query("SELECT * FROM activity_types ORDER BY sortOrder, name")
    suspend fun all(): List<ActivityTypeEntity>

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM activity_types")
    suspend fun maxSortOrder(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(type: ActivityTypeEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(types: List<ActivityTypeEntity>)

    @Query("DELETE FROM activity_types")
    suspend fun deleteAll()
}
