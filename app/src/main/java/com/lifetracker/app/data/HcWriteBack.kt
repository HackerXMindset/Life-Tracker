package com.lifetracker.app.data

import android.content.Context
import androidx.core.content.edit
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.MealType
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Mass
import androidx.health.connect.client.units.Volume
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * What to send and what to take back: the pure part of [HcWriteBack], with no Android in it so it can be tested.
 * [desired] and [written] map a record's fixed id to a fingerprint of what it holds.
 */
object WritePlan {
    class Plan(val send: List<String>, val remove: List<String>)

    fun plan(desired: Map<String, String>, written: Map<String, String>): Plan =
        Plan(
            send = desired.filter { written[it.key] != it.value }.keys.sorted(),
            remove = written.keys.filter { it !in desired }.sorted(),
        )

    const val MEAL = "kairos-meal-"
    const val WATER = "kairos-water-"
    const val WEIGHT = "kairos-weight-"

    fun fingerprint(vararg parts: Any?): String = parts.joinToString("|").hashCode().toUInt().toString(16)

    /** The kind of record a fixed id belongs to. */
    fun kindOf(id: String): String = when {
        id.startsWith(MEAL) -> "meal"
        id.startsWith(WATER) -> "water"
        id.startsWith(WEIGHT) -> "weight"
        else -> ""
    }

    /** Health Connect's own meal kinds, by the name the app uses. 0 is "unknown". */
    fun mealKind(type: String): String = when (type.lowercase()) {
        "breakfast", "lunch", "dinner", "snack" -> type.lowercase()
        else -> ""
    }

    /** Whether a meal is worth sending: it has calories. */
    fun worthSending(kcal: Double): Boolean = kcal > 0.0

    /** Records of at most 1000 at a time are what Health Connect takes. */
    const val BATCH = 500
}

/**
 * Sends what you log here to Health Connect, so other apps (Google Fit, your watch's app) see it: every meal with its calories and
 * main nutrients, the water of each day and each day's weight. Phone-recorded walks and runs are deliberately not sent.
 * Each record has a fixed id, so an edited meal replaces its old record and a deleted one is removed. What was sent is
 * remembered here, so only changes travel. Runs after every Health sync; does nothing until you switch it on and allow it.
 */
object HcWriteBack {
    private const val PREFS = "hc_writeback"
    private val lock = Mutex()

    val PERMISSIONS: Set<String> = setOf(
        HealthPermission.getWritePermission(NutritionRecord::class),
        HealthPermission.getWritePermission(HydrationRecord::class),
        HealthPermission.getWritePermission(WeightRecord::class),
    )

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun enabled(context: Context): Boolean = prefs(context).getBoolean("on", false)

    fun setEnabled(context: Context, on: Boolean) = prefs(context).edit { putBoolean("on", on) }

    /** How many records have been sent so far. */
    fun sentCount(context: Context): Int = readWritten(context).size

    fun lastRun(context: Context): Long = prefs(context).getLong("last_run", 0L)

    fun lastError(context: Context): String = prefs(context).getString("error", "").orEmpty()

    suspend fun granted(context: Context): Boolean = HealthConnectSync.granted(context).containsAll(PERMISSIONS)

    private fun readWritten(context: Context): Map<String, String> {
        val text = prefs(context).getString("written", "") ?: ""
        if (text.isEmpty()) return emptyMap()
        return runCatching {
            val o = JSONObject(text)
            o.keys().asSequence().associateWith { o.getString(it) }
        }.getOrDefault(emptyMap())
    }

    private fun saveWritten(context: Context, map: Map<String, String>) {
        val o = JSONObject()
        map.forEach { (k, v) -> o.put(k, v) }
        prefs(context).edit { putString("written", o.toString()) }
    }

    private class Wanted(val fingerprint: String, val build: (Long) -> Record)

    /** Sends the changes. Returns false when it is off, not allowed, or Health Connect is missing. */
    suspend fun run(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (!enabled(context)) return@withContext false
        if (HealthConnectSync.status(context) != HealthConnectClient.SDK_AVAILABLE) return@withContext false
        if (!lock.tryLock()) return@withContext true
        try {
            val client = HealthConnectClient.getOrCreate(context)
            if (!client.permissionController.getGrantedPermissions().containsAll(PERMISSIONS)) return@withContext false
            val wanted = wanted(context)
            val written = readWritten(context).toMutableMap()
            val plan = WritePlan.plan(wanted.mapValues { it.value.fingerprint }, written)
            val version = System.currentTimeMillis()
            try {
                for (batch in plan.remove.chunked(WritePlan.BATCH)) {
                    for ((kind, ids) in batch.groupBy { WritePlan.kindOf(it) }) {
                        when (kind) {
                            "meal" -> client.deleteRecords(NutritionRecord::class, emptyList(), ids)
                            "water" -> client.deleteRecords(HydrationRecord::class, emptyList(), ids)
                            "weight" -> client.deleteRecords(WeightRecord::class, emptyList(), ids)
                        }
                    }
                    batch.forEach { written.remove(it) }
                    saveWritten(context, written)
                }
                for (batch in plan.send.chunked(WritePlan.BATCH)) {
                    client.insertRecords(batch.map { wanted.getValue(it).build(version) })
                    batch.forEach { written[it] = wanted.getValue(it).fingerprint }
                    saveWritten(context, written)
                }
                prefs(context).edit { putLong("last_run", System.currentTimeMillis()); remove("error") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Progress so far is kept; the rest goes next time.
                prefs(context).edit { putString("error", (e.message ?: e.javaClass.simpleName).take(160)) }
            }
            true
        } finally {
            lock.unlock()
        }
    }

    /** Takes back everything this app sent, for when you switch it off and want it gone. */
    suspend fun removeAll(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (HealthConnectSync.status(context) != HealthConnectClient.SDK_AVAILABLE) return@withContext false
        val client = HealthConnectClient.getOrCreate(context)
        if (!client.permissionController.getGrantedPermissions().containsAll(PERMISSIONS)) return@withContext false
        val written = readWritten(context).toMutableMap()
        try {
            for (batch in written.keys.toList().chunked(WritePlan.BATCH)) {
                for ((kind, ids) in batch.groupBy { WritePlan.kindOf(it) }) {
                    when (kind) {
                        "meal" -> client.deleteRecords(NutritionRecord::class, emptyList(), ids)
                        "water" -> client.deleteRecords(HydrationRecord::class, emptyList(), ids)
                        "weight" -> client.deleteRecords(WeightRecord::class, emptyList(), ids)
                    }
                }
                batch.forEach { written.remove(it) }
                saveWritten(context, written)
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    private suspend fun wanted(context: Context): Map<String, Wanted> {
        val db = AppDatabase.get(context)
        val zone = ZoneId.systemDefault()
        val out = LinkedHashMap<String, Wanted>()

        for (m in db.foodDao().allMeals()) {
            if (!WritePlan.worthSending(m.kcal)) continue
            val id = WritePlan.MEAL + m.id
            val date = runCatching { LocalDate.parse(m.date) }.getOrNull() ?: continue
            val start = date.atStartOfDay(zone).plusMinutes(m.minuteOfDay.toLong()).toInstant()
            out[id] = Wanted(
                WritePlan.fingerprint(m.date, m.minuteOfDay, m.name, m.mealType, m.grams, m.kcal100, m.protein100, m.carbs100, m.fat100, m.fiber100, m.sugar100, m.sodium100, m.sat100),
            ) { version -> nutrition(id, version, m, start, zone) }
        }

        for (w in db.foodDao().allWater()) {
            if (w.ml <= 0) continue
            val date = runCatching { LocalDate.parse(w.date) }.getOrNull() ?: continue
            val id = WritePlan.WATER + w.date
            val start = date.atStartOfDay(zone).toInstant()
            val end = date.plusDays(1).atStartOfDay(zone).toInstant().minusSeconds(60)
            out[id] = Wanted(WritePlan.fingerprint(w.date, w.ml)) { version ->
                HydrationRecord(
                    startTime = start, startZoneOffset = zone.rules.getOffset(start),
                    endTime = end, endZoneOffset = zone.rules.getOffset(end),
                    volume = Volume.milliliters(w.ml.toDouble()),
                    metadata = Metadata.manualEntry(clientRecordId = id, clientRecordVersion = version),
                )
            }
        }

        for (w in db.foodExtrasDao().allWeights()) {
            if (w.kg <= 0.0) continue
            val date = runCatching { LocalDate.parse(w.date) }.getOrNull() ?: continue
            val id = WritePlan.WEIGHT + w.date
            val time = date.atStartOfDay(zone).plusHours(8).toInstant()
            out[id] = Wanted(WritePlan.fingerprint(w.date, w.kg)) { version ->
                WeightRecord(
                    time = time, zoneOffset = zone.rules.getOffset(time),
                    weight = Mass.kilograms(w.kg),
                    metadata = Metadata.manualEntry(clientRecordId = id, clientRecordVersion = version),
                )
            }
        }
        return out
    }

    private fun nutrition(id: String, version: Long, m: MealEntity, start: Instant, zone: ZoneId): NutritionRecord {
        val end = start.plusSeconds(60)
        fun grams(v: Double): Mass? = if (v > 0.0) Mass.grams(v) else null
        return NutritionRecord(
            startTime = start, startZoneOffset = zone.rules.getOffset(start),
            endTime = end, endZoneOffset = zone.rules.getOffset(end),
            metadata = Metadata.manualEntry(clientRecordId = id, clientRecordVersion = version),
            name = m.name,
            mealType = when (WritePlan.mealKind(m.mealType)) {
                "breakfast" -> MealType.MEAL_TYPE_BREAKFAST
                "lunch" -> MealType.MEAL_TYPE_LUNCH
                "dinner" -> MealType.MEAL_TYPE_DINNER
                "snack" -> MealType.MEAL_TYPE_SNACK
                else -> MealType.MEAL_TYPE_UNKNOWN
            },
            energy = Energy.kilocalories(m.kcal),
            protein = grams(m.protein),
            totalCarbohydrate = grams(m.carbs),
            totalFat = grams(m.fat),
            dietaryFiber = grams(m.fiber),
            sugar = grams(m.sugar),
            sodium = grams(m.sodiumMg / 1000.0),
            saturatedFat = grams(m.sat100 * m.grams / 100),
        )
    }
}
