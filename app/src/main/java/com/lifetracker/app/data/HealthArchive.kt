package com.lifetracker.app.data

import android.content.Context
import androidx.core.content.edit
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.reflect.KClass
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * One record from Health Connect, kept exactly as it was read: its type, when it started and ended, which app wrote it ([source], for example
 * the Health Sync app) and every value in it as JSON, squeezed with gzip ([data]). Nothing here is ever deleted, so years of data stay.
 */
@Entity(tableName = "hc_records", indices = [Index(value = ["type", "startMs"])])
data class HcRecordEntity(
    @PrimaryKey val id: String,
    val type: String,
    val startMs: Long,
    val endMs: Long,
    val source: String,
    val modifiedMs: Long,
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB) val data: ByteArray,
)

/** The GPS route of a workout: [points] of them, kept as gzip JSON ([data]). [points] 0 means the workout has no route; -1 means Health Connect wants your OK first. */
@Entity(tableName = "hc_routes")
data class HcRouteEntity(
    @PrimaryKey val sessionId: String,
    val points: Int,
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB) val data: ByteArray,
    val savedMs: Long,
)

/** Whether a workout's route is saved ([points] above 0), absent (0) or waiting for your OK (-1). */
data class HcRouteState(val sessionId: String, val points: Int)

/** How much of one record type is saved, and from when to when. */
data class HcTypeSummary(val type: String, val n: Int, val firstMs: Long, val lastMs: Long)

@Dao
interface HcDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(list: List<HcRecordEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRoute(route: HcRouteEntity)

    // For the backup: everything saved, and adding back only what is missing (a saved record or route is never overwritten).
    @Query("SELECT * FROM hc_records ORDER BY startMs")
    suspend fun allRecords(): List<HcRecordEntity>

    @Query("SELECT * FROM hc_routes")
    suspend fun allRoutes(): List<HcRouteEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMissingRecords(list: List<HcRecordEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMissingRoutes(list: List<HcRouteEntity>)

    @Query("SELECT type, COUNT(*) AS n, MIN(startMs) AS firstMs, MAX(startMs) AS lastMs FROM hc_records GROUP BY type ORDER BY type")
    fun summary(): Flow<List<HcTypeSummary>>

    @Query("DELETE FROM hc_records WHERE source = :source")
    suspend fun deleteFromSource(source: String)

    @Query("SELECT id FROM hc_records WHERE type = 'ExerciseSessionRecord' AND id NOT IN (SELECT sessionId FROM hc_routes) ORDER BY startMs DESC")
    suspend fun sessionsWithoutRoute(): List<String>

    @Query("SELECT * FROM hc_records WHERE type = :type AND startMs >= :from AND startMs < :to ORDER BY startMs")
    suspend fun range(type: String, from: Long, to: Long): List<HcRecordEntity>

    /** Records that overlap a stretch of time (a night's sleep, a workout), not only those that start in it. */
    @Query("SELECT * FROM hc_records WHERE type = :type AND endMs > :from AND startMs < :to ORDER BY startMs")
    suspend fun overlapping(type: String, from: Long, to: Long): List<HcRecordEntity>

    @Query("SELECT * FROM hc_records WHERE type = 'ExerciseSessionRecord' ORDER BY startMs DESC LIMIT :n")
    suspend fun workouts(n: Int): List<HcRecordEntity>

    @Query("SELECT * FROM hc_records WHERE id = :id")
    suspend fun record(id: String): HcRecordEntity?

    @Query("SELECT * FROM hc_routes WHERE sessionId = :id")
    suspend fun route(id: String): HcRouteEntity?

    @Query("SELECT sessionId, points FROM hc_routes")
    fun routeStates(): Flow<List<HcRouteState>>

    @Query("SELECT sessionId FROM hc_routes WHERE points = -1 ORDER BY savedMs DESC")
    suspend fun routesNeedingOk(): List<String>

    @Query("SELECT COUNT(*) FROM hc_routes WHERE points > 0")
    fun routesSaved(): Flow<Int>

    @Query("SELECT COUNT(*) FROM hc_routes WHERE points = -1")
    fun routesWaiting(): Flow<Int>

    @Query("SELECT data FROM hc_records WHERE type = :type ORDER BY startMs DESC LIMIT :limit")
    suspend fun latest(type: String, limit: Int): List<ByteArray>
}

/** Turns Health Connect records (and any other object made of plain values) into JSON, without knowing each record type in advance. */
object HcJson {
    private const val MAX_DEPTH = 7
    private val SKIP_KEYS = setOf("class", "metadata", "exerciseRouteResult")

    fun toJson(value: Any?, depth: Int = 0): Any = when (value) {
        null -> JSONObject.NULL
        is Boolean, is String, is Int, is Long -> value
        is Double -> if (value.isFinite()) value else JSONObject.NULL
        is Float -> if (value.isFinite()) value.toDouble() else JSONObject.NULL
        is Number -> value.toDouble()
        is Instant -> value.toString()
        is ZoneOffset -> value.totalSeconds
        is Duration -> value.seconds
        is Enum<*> -> value.name
        is Collection<*> -> JSONArray().also { a -> value.forEach { a.put(toJson(it, depth + 1)) } }
        else -> unit(value) ?: obj(value, depth)
    }

    /** Health Connect's measurement classes (Length, Energy, Mass...) as one plain number in a fixed unit. */
    private fun unit(v: Any): Any? {
        if (!v.javaClass.name.startsWith("androidx.health.connect.client.units.")) return null
        val getter = when (v.javaClass.simpleName) {
            "Energy" -> "getInKilocalories"
            "Length" -> "getInMeters"
            "Mass" -> "getInGrams"
            "Power" -> "getInWatts"
            "Pressure" -> "getInMillimetersOfMercury"
            "Temperature", "TemperatureDelta" -> "getInCelsius"
            "Velocity" -> "getInMetersPerSecond"
            "Volume" -> "getInLiters"
            "Percentage" -> "getValue"
            "BloodGlucose" -> "getInMillimolesPerLiter"
            else -> return v.toString()
        }
        return runCatching { toJson(v.javaClass.getMethod(getter).invoke(v)) }.getOrElse { v.toString() }
    }

    private fun obj(v: Any, depth: Int): Any {
        if (depth > MAX_DEPTH) return v.toString()
        val out = JSONObject()
        for (m in v.javaClass.methods) {
            if (m.parameterCount != 0 || java.lang.reflect.Modifier.isStatic(m.modifiers) || m.returnType == Void.TYPE) continue
            val name = m.name
            val key = when {
                name.startsWith("get") && name.length > 3 -> name.substring(3).replaceFirstChar { it.lowercase() }
                name.startsWith("is") && name.length > 2 && m.returnType == java.lang.Boolean.TYPE -> name
                else -> continue
            }
            if (key in SKIP_KEYS && depth == 0 || key == "class") continue
            val got = try { m.invoke(v) } catch (e: Exception) { continue }
            out.put(key, toJson(got, depth + 1))
        }
        return out
    }

    fun gzip(text: String): ByteArray {
        val bytes = ByteArrayOutputStream()
        GZIPOutputStream(bytes).use { it.write(text.toByteArray(Charsets.UTF_8)) }
        return bytes.toByteArray()
    }

    fun gunzip(data: ByteArray): String = GZIPInputStream(ByteArrayInputStream(data)).use { it.readBytes().toString(Charsets.UTF_8) }
}

/**
 * Copies everything Health Connect holds (heart rate, sleep, SpO2, workouts, routes and the rest; whatever Health Sync or any other app put there)
 * into the app's own database and keeps it for good. It runs while the app is open, in 60-day slices from the oldest record to now, and on later
 * runs only re-reads the last week. Records that Health Connect later removes stay here.
 */
object HealthArchive {
    const val HISTORY_PERMISSION = "android.permission.health.READ_HEALTH_DATA_HISTORY"
    const val ROUTE_PERMISSION = "android.permission.health.READ_EXERCISE_ROUTES"

    /** The record types to copy, by class name; a name this version of Health Connect does not have is skipped. */
    val TYPES: List<String> = listOf(
        "StepsRecord", "DistanceRecord", "SpeedRecord", "StepsCadenceRecord", "ElevationGainedRecord", "FloorsClimbedRecord", "PowerRecord",
        "ActiveCaloriesBurnedRecord", "TotalCaloriesBurnedRecord", "BasalMetabolicRateRecord",
        "ExerciseSessionRecord", "SleepSessionRecord",
        "HeartRateRecord", "RestingHeartRateRecord", "HeartRateVariabilityRmssdRecord", "OxygenSaturationRecord", "RespiratoryRateRecord",
        "Vo2MaxRecord", "SkinTemperatureRecord", "BodyTemperatureRecord", "BloodPressureRecord", "BloodGlucoseRecord",
        "WeightRecord", "HeightRecord", "BodyFatRecord", "LeanBodyMassRecord", "BoneMassRecord", "BodyWaterMassRecord",
        "HydrationRecord", "NutritionRecord", "MindfulnessSessionRecord",
    )

    private const val PREFS = "hc_archive"
    private const val SLICE_DAYS = 60L
    private const val OVERLAP_DAYS = 7L
    private const val DUE_MS = 20 * 60_000L
    private val FLOOR: Instant = Instant.parse("2015-01-01T00:00:00Z")
    private val lock = Mutex()

    /** This app's own package: what it sent to Health Connect (see HcWriteBack) is not copied back into the archive. */
    @Volatile private var own = ""
    private val _progress = MutableStateFlow("")

    /** What the copy is doing right now, empty when idle. */
    val progress: StateFlow<String> = _progress

    @Suppress("UNCHECKED_CAST")
    fun recordClass(name: String): KClass<Record>? =
        runCatching { Class.forName("androidx.health.connect.client.records.$name").kotlin as KClass<Record> }.getOrNull()

    /** "HeartRateRecord" as "Heart rate". */
    fun label(type: String): String {
        val words = type.removeSuffix("Record").replace(Regex("(?<=[a-z0-9])(?=[A-Z])"), " ").lowercase()
        return words.replaceFirstChar { it.uppercase() }
    }

    /** What to ask Health Connect for: every type above, the workout routes and the right to read old data. */
    fun requestSet(): Set<String> =
        TYPES.mapNotNull { n -> recordClass(n)?.let { HealthPermission.getReadPermission(it) } }.toSet() + ROUTE_PERMISSION + HISTORY_PERMISSION

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun lastRun(context: Context): Long = prefs(context).getLong("last_run", 0L)

    /** Why a type could not be read on the last run, or empty. */
    fun error(context: Context, type: String): String = prefs(context).getString("err_$type", "").orEmpty()

    fun note(context: Context): String = prefs(context).getString("note", "").orEmpty()

    /** Runs the copy when it has not run for 20 minutes. Safe to call often. */
    suspend fun syncIfDue(context: Context) {
        if (System.currentTimeMillis() - lastRun(context) < DUE_MS) return
        sync(context)
    }

    /** Copies everything new. Returns false when Health Connect is missing or no type is allowed. */
    suspend fun sync(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (HealthConnectSync.status(context) != HealthConnectClient.SDK_AVAILABLE) return@withContext false
        if (!lock.tryLock()) return@withContext true
        try {
            val client = HealthConnectClient.getOrCreate(context)
            val granted = client.permissionController.getGrantedPermissions()
            val dao = AppDatabase.get(context).hcDao()
            own = context.packageName
            dao.deleteFromSource(own)
            val prefs = prefs(context)
            val problems = ArrayList<String>()
            var any = false
            var stopped = false
            for (name in TYPES) {
                if (stopped) break
                val kclass = recordClass(name) ?: continue
                if (HealthPermission.getReadPermission(kclass) !in granted) continue
                any = true
                try {
                    syncType(client, dao, prefs, name, kclass, HISTORY_PERMISSION in granted)
                    prefs.edit { remove("err_$name") }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val text = e.message ?: e.javaClass.simpleName
                    problems += label(name) + ": " + text
                    prefs.edit { putString("err_$name", text.take(160)) }
                    // Health Connect limits how much one app may read; stop and carry on next time.
                    if (text.contains("quota", true) || text.contains("rate", true)) stopped = true
                }
            }
            if (any) syncRoutes(client, dao)
            _progress.value = ""
            if (any) runCatching { HcTimeline.applySleep(context) }
            prefs.edit {
                putLong("last_run", System.currentTimeMillis())
                putString("note", if (problems.isEmpty()) "" else "Some types could not be read this time: " + problems.joinToString("; ").take(300))
            }
            any
        } finally {
            _progress.value = ""
            lock.unlock()
        }
    }

    private suspend fun syncType(
        client: HealthConnectClient,
        dao: HcDao,
        prefs: android.content.SharedPreferences,
        name: String,
        kclass: KClass<Record>,
        historyAllowed: Boolean,
    ) {
        val now = Instant.now()
        var earliest = prefs.getLong("earliest_$name", 0L)
        if (earliest <= 0L) {
            // One record, oldest first, tells where this type begins.
            val probe = try {
                client.readRecords(
                    ReadRecordsRequest(recordType = kclass, timeRangeFilter = TimeRangeFilter.between(FLOOR, now), pageSize = 1),
                ).records.firstOrNull()?.let { startOf(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (historyAllowed) throw e
                now.minus(Duration.ofDays(29))
            }
            if (probe == null) return
            earliest = probe.toEpochMilli()
            prefs.edit { putLong("earliest_$name", earliest) }
        }
        val syncedTo = prefs.getLong("synced_$name", 0L)
        var from = if (syncedTo > 0L) maxOf(earliest, syncedTo - OVERLAP_DAYS * 86_400_000L) else earliest
        var saved = 0
        while (from < now.toEpochMilli()) {
            val to = minOf(from + SLICE_DAYS * 86_400_000L, now.toEpochMilli())
            var token: String? = null
            do {
                val response = client.readRecords(
                    ReadRecordsRequest(
                        recordType = kclass,
                        timeRangeFilter = TimeRangeFilter.between(Instant.ofEpochMilli(from), Instant.ofEpochMilli(to)),
                        pageSize = 1000,
                        pageToken = token,
                    ),
                )
                val rows = response.records.filter { it.metadata.dataOrigin.packageName != own }.map { toEntity(name, it) }
                if (rows.isNotEmpty()) dao.upsert(rows)
                saved += rows.size
                _progress.value = label(name) + ": " + saved + " saved"
                token = response.pageToken
            } while (!token.isNullOrEmpty())
            from = to
        }
        prefs.edit { putLong("synced_$name", now.toEpochMilli()) }
    }

    /** Workout routes: asks for each workout that has none saved yet. Routes Health Connect wants your OK for are marked, to be allowed on the Health data page. */
    private suspend fun syncRoutes(client: HealthConnectClient, dao: HcDao) {
        for (id in dao.sessionsWithoutRoute().take(2000)) {
            _progress.value = "Workout routes"
            val record = try {
                client.readRecord(ExerciseSessionRecord::class, id).record
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                continue
            }
            val result = runCatching { record.javaClass.getMethod("getExerciseRouteResult").invoke(record) }.getOrNull() ?: continue
            val now = System.currentTimeMillis()
            when (result.javaClass.simpleName) {
                "Data" -> {
                    val route = runCatching { result.javaClass.getMethod("getExerciseRoute").invoke(result) }.getOrNull()
                    saveRoute(dao, id, route, now)
                }
                "NoData" -> dao.upsertRoute(HcRouteEntity(id, 0, HcJson.gzip("[]"), now))
                else -> dao.upsertRoute(HcRouteEntity(id, -1, HcJson.gzip("[]"), now))
            }
        }
    }

    /** Saves a route (Health Connect's route object) for a workout. */
    suspend fun saveRoute(context: Context, sessionId: String, route: Any?) = saveRoute(AppDatabase.get(context).hcDao(), sessionId, route, System.currentTimeMillis())

    private suspend fun saveRoute(dao: HcDao, sessionId: String, route: Any?, now: Long) {
        val json = HcJson.toJson(route)
        val points = (json as? JSONObject)?.optJSONArray("route")?.length() ?: 0
        dao.upsertRoute(HcRouteEntity(sessionId, points, HcJson.gzip(json.toString()), now))
    }

    private fun startOf(record: Record): Instant? = instant(record, "getStartTime") ?: instant(record, "getTime")

    private fun instant(record: Record, getter: String): Instant? =
        runCatching { record.javaClass.getMethod(getter).invoke(record) as? Instant }.getOrNull()

    private fun toEntity(type: String, record: Record): HcRecordEntity {
        val start = startOf(record) ?: Instant.EPOCH
        val end = instant(record, "getEndTime") ?: start
        val meta = record.metadata
        return HcRecordEntity(
            id = meta.id,
            type = type,
            startMs = start.toEpochMilli(),
            endMs = end.toEpochMilli(),
            source = meta.dataOrigin.packageName,
            modifiedMs = meta.lastModifiedTime.toEpochMilli(),
            data = HcJson.gzip(HcJson.toJson(record).toString()),
        )
    }
}
