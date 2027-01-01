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

/*
 * A plain "ends after the range starts and starts before it ends" makes SQLite walk the whole history up to the range: three years
 * took 80 ms a day and 10 seconds for a 90-day Stats page. These two read only the records that start inside the range, plus the
 * last few that started before it, to catch one still running into it. Records follow each other, so a few is plenty.
 */
const val BLOCKS_IN_RANGE =
    "SELECT * FROM program_block WHERE startMs >= :fromMs AND startMs < :toMs AND endMs > :fromMs " +
        "UNION ALL SELECT * FROM (SELECT * FROM program_block WHERE startMs < :fromMs ORDER BY startMs DESC LIMIT 20) " +
        "WHERE endMs > :fromMs ORDER BY startMs"

const val VISITS_IN_RANGE =
    "SELECT * FROM site_visit WHERE startMs >= :fromMs AND startMs < :toMs AND endMs > :fromMs " +
        "UNION ALL SELECT * FROM (SELECT * FROM site_visit WHERE startMs < :fromMs ORDER BY startMs DESC LIMIT 20) " +
        "WHERE endMs > :fromMs ORDER BY startMs"

@Dao
interface ActivityDao {
    @Insert
    suspend fun insertBlock(block: ProgramBlockEntity): Long

    @Query("UPDATE program_block SET endMs = :endMs WHERE id = :id")
    suspend fun setBlockEnd(id: Long, endMs: Long)

    /** The records of a day or other range, for showing it. Fast however long the history is (see [BLOCKS_IN_RANGE]). */
    @Query(BLOCKS_IN_RANGE)
    suspend fun blocksBetween(fromMs: Long, toMs: Long): List<ProgramBlockEntity>

    /** Every record that touches the range, however old its start. Reads the whole history, so only deleting uses it. */
    @Query("SELECT * FROM program_block WHERE endMs > :fromMs AND startMs < :toMs ORDER BY startMs")
    suspend fun everyProgramBlockTouching(fromMs: Long, toMs: Long): List<ProgramBlockEntity>

    @Query("DELETE FROM program_block WHERE id = :id")
    suspend fun deleteBlock(id: Long)

    @Query("DELETE FROM program_block WHERE endMs < :beforeMs")
    suspend fun deleteBlocksBefore(beforeMs: Long)

    @Insert
    suspend fun insertVisit(visit: SiteVisitEntity): Long

    @Query("UPDATE site_visit SET endMs = :endMs, audibleMs = :audibleMs WHERE id = :id")
    suspend fun setVisitEnd(id: Long, endMs: Long, audibleMs: Long)

    /** The records of a day or other range, for showing it. Fast however long the history is (see [VISITS_IN_RANGE]). */
    @Query(VISITS_IN_RANGE)
    suspend fun visitsBetween(fromMs: Long, toMs: Long): List<SiteVisitEntity>

    /** Every record that touches the range, however old its start. Reads the whole history, so only deleting uses it. */
    @Query("SELECT * FROM site_visit WHERE endMs > :fromMs AND startMs < :toMs ORDER BY startMs")
    suspend fun everySiteVisitTouching(fromMs: Long, toMs: Long): List<SiteVisitEntity>

    @Query("DELETE FROM site_visit WHERE id = :id")
    suspend fun deleteVisit(id: Long)

    @Query("DELETE FROM site_visit WHERE endMs < :beforeMs")
    suspend fun deleteVisitsBefore(beforeMs: Long)

    /** When the newest records whose program or window title is [like] started, for search. */
    @Query("SELECT startMs FROM program_block WHERE process LIKE :like ESCAPE '\\' OR title LIKE :like ESCAPE '\\' ORDER BY startMs DESC LIMIT :limit")
    suspend fun programStartsLike(like: String, limit: Int): List<Long>

    @Query("SELECT startMs FROM site_visit WHERE site LIKE :like ESCAPE '\\' OR title LIKE :like ESCAPE '\\' ORDER BY startMs DESC LIMIT :limit")
    suspend fun siteStartsLike(like: String, limit: Int): List<Long>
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
