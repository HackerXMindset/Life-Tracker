package com.lifetracker.app.data

import androidx.room.ConstructedBy
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor

/** A stretch of time in one program on the PC. */
@Entity(tableName = "program_block", indices = [Index("startMs")])
data class ProgramBlockEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startMs: Long,
    val endMs: Long,
    val process: String,
    val title: String?,
)

/** A stretch of time on one website, from the browser extension. */
@Entity(tableName = "site_visit", indices = [Index("startMs")])
data class SiteVisitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startMs: Long,
    val endMs: Long,
    val site: String,
    val page: String?,
    val title: String?,
    val isPrivate: Boolean,
    val audibleMs: Long,
)

@Dao
interface ActivityDao {
    @Insert
    suspend fun insertBlock(block: ProgramBlockEntity): Long

    @Query("UPDATE program_block SET endMs = :endMs WHERE id = :id")
    suspend fun setBlockEnd(id: Long, endMs: Long)

    @Query("SELECT * FROM program_block WHERE endMs > :fromMs AND startMs < :toMs ORDER BY startMs")
    suspend fun blocksBetween(fromMs: Long, toMs: Long): List<ProgramBlockEntity>

    @Query("DELETE FROM program_block WHERE id = :id")
    suspend fun deleteBlock(id: Long)

    @Query("DELETE FROM program_block WHERE endMs < :beforeMs")
    suspend fun deleteBlocksBefore(beforeMs: Long)

    @Insert
    suspend fun insertVisit(visit: SiteVisitEntity): Long

    @Query("UPDATE site_visit SET endMs = :endMs, audibleMs = :audibleMs WHERE id = :id")
    suspend fun setVisitEnd(id: Long, endMs: Long, audibleMs: Long)

    @Query("SELECT * FROM site_visit WHERE endMs > :fromMs AND startMs < :toMs ORDER BY startMs")
    suspend fun visitsBetween(fromMs: Long, toMs: Long): List<SiteVisitEntity>

    @Query("DELETE FROM site_visit WHERE id = :id")
    suspend fun deleteVisit(id: Long)

    @Query("DELETE FROM site_visit WHERE endMs < :beforeMs")
    suspend fun deleteVisitsBefore(beforeMs: Long)
}

/**
 * What the PC records about itself: programs and websites, as blocks of time. A file of its own (activity.db) so tracking never
 * depends on, or gets in the way of, the rest of the PC database.
 */
@Database(entities = [ProgramBlockEntity::class, SiteVisitEntity::class], version = 1, exportSchema = false)
@ConstructedBy(ActivityDatabaseConstructor::class)
abstract class ActivityDatabase : RoomDatabase() {
    abstract fun activityDao(): ActivityDao
}

// Room writes the real version of this for each target.
@Suppress("NO_ACTUAL_FOR_EXPECT", "EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")
expect object ActivityDatabaseConstructor : RoomDatabaseConstructor<ActivityDatabase> {
    override fun initialize(): ActivityDatabase
}
