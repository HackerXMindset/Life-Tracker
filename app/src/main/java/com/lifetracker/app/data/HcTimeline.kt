package com.lifetracker.app.data

import android.content.Context
import java.time.Instant
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * What the band's data (kept in [HealthArchive]) adds to the Timeline: the night's real sleep, and the workouts. A band walk, run or
 * ride that the phone also recorded as a trip is the same journey, so the trip is shown with the band's numbers instead of twice.
 */
object HcTimeline {
    /** A night shorter than this (asleep) is not a night; it is a nap and stays off the Timeline's sleep row. */
    const val MIN_NIGHT_MIN = 120.0

    /** One workout, with what the Timeline shows about it. */
    class Workout(
        val id: String,
        val title: String,
        val type: Int,
        val startMs: Long,
        val endMs: Long,
        val distanceM: Double?,
        val avgHr: Int?,
        val kcal: Int?,
        val hasRoute: Boolean,
    )

    /** A short sleep in the day: when it was and how much of it was asleep. */
    class Nap(val startMs: Long, val endMs: Long, val asleepMin: Int)

    const val MIN_NAP_MIN = 15.0

    /** How far a short sleep must be from a real night to count as a nap and not the night's own broken-off end. */
    private const val NIGHT_GAP_MS = 2 * 60 * 60_000L

    /**
     * The naps that began between [startMs] and [endMs]: sleeps of at least [MIN_NAP_MIN] but under [MIN_NIGHT_MIN] asleep, that
     * are not within two hours of a real night (that would be the night itself, woken for a while).
     */
    fun naps(nights: List<HcMetrics.Night>, startMs: Long, endMs: Long): List<Nap> {
        val real = nights.filter { it.asleepMin >= MIN_NIGHT_MIN }
        return nights.filter { n ->
            n.asleepMin >= MIN_NAP_MIN && n.asleepMin < MIN_NIGHT_MIN && n.startMs in startMs until endMs &&
                real.none { it.startMs < n.endMs + NIGHT_GAP_MS && n.startMs < it.endMs + NIGHT_GAP_MS }
        }.map { Nap(it.startMs, it.endMs, it.asleepMin.roundToInt()) }.sortedBy { it.startMs }
    }

    /** The naps of one day, from the saved sleep stages. */
    suspend fun napsBetween(dao: HcDao, startMs: Long, endMs: Long): List<Nap> = withContext(Dispatchers.Default) {
        val pad = 12 * 60 * 60_000L
        val rows = dao.overlapping(HcMetrics.Metric.SLEEP.type, startMs - pad, endMs + pad).map { HcMetrics.row(it) }
        naps(HcMetrics.nights(rows), startMs, endMs)
    }

    /** The trip mode a workout type is a journey of, or null when it is not a way of getting about (gym, yoga, a treadmill). */
    fun travelMode(type: Int): String? = when (type) {
        79, 37 -> "walk"
        56 -> "run"
        8 -> "cycle"
        else -> null
    }

    /** Works out the last [days] nights from the saved stages and saves each as the night's sleep, unless you edited it. */
    suspend fun applySleep(context: Context, days: Int = 14) = withContext(Dispatchers.IO) {
        val db = AppDatabase.get(context)
        val zone = ZoneId.systemDefault()
        val today = java.time.LocalDate.now(zone)
        val from = today.minusDays(days.toLong()).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val rows = db.hcDao().overlapping(HcMetrics.Metric.SLEEP.type, from, to).map { HcMetrics.row(it) }
        val byDay = HcMetrics.nights(rows).groupBy { Instant.ofEpochMilli(it.endMs).atZone(zone).toLocalDate() }
        val sleepDao = db.sleepDao()
        for ((day, list) in byDay) {
            val main = list.maxByOrNull { it.endMs - it.startMs } ?: continue
            if (main.asleepMin < MIN_NIGHT_MIN) continue
            val key = day.toString()
            if (!SleepStats.mayReplace(sleepDao.night(key), SleepStats.HEALTH_CONNECT)) continue
            sleepDao.upsert(
                SleepNightEntity(key, main.startMs, main.endMs, SleepStats.HEALTH_CONNECT, main.asleepMin.roundToInt(), HcMetrics.nightDetail(main)),
            )
        }
    }

    /** The workouts that began between [startMs] and [endMs], with distance, heart rate and energy worked out from the saved records. */
    suspend fun workoutsBetween(dao: HcDao, startMs: Long, endMs: Long): List<Workout> = withContext(Dispatchers.Default) {
        dao.range(HcMetrics.Metric.EXERCISE.type, startMs, endMs).map { entity ->
            val w = HcMetrics.workout(entity.id, HcMetrics.row(entity))
            val from = w.startMs - 60_000L
            val to = w.endMs + 60_000L
            fun readings(metric: HcMetrics.Metric, rows: List<HcRecordEntity>) =
                rows.map { HcMetrics.row(it) }.flatMap { HcMetrics.readings(metric, it) }.filter { it.ms in from..to }
            val dist = readings(HcMetrics.Metric.DISTANCE, dao.overlapping(HcMetrics.Metric.DISTANCE.type, w.startMs, w.endMs)).takeIf { it.isNotEmpty() }?.sumOf { it.v * 1000.0 }
            val hr = readings(HcMetrics.Metric.HEART, dao.overlapping(HcMetrics.Metric.HEART.type, w.startMs, w.endMs)).filter { it.ms in w.startMs..w.endMs }
            val kcal = readings(HcMetrics.Metric.ACTIVE, dao.overlapping(HcMetrics.Metric.ACTIVE.type, w.startMs, w.endMs)).takeIf { it.isNotEmpty() }?.sumOf { it.v }
            val route = dao.route(entity.id)
            val hasRoute = route != null && route.points > 0
            val metres = dist ?: if (hasRoute) HcMetrics.routeMeters(HcMetrics.route(HcJson.gunzip(route!!.data))) else null
            Workout(
                entity.id, w.title, w.type, w.startMs, w.endMs,
                metres?.takeIf { it > 0.0 },
                if (hr.isEmpty()) null else hr.map { it.v }.average().roundToInt(),
                kcal?.roundToInt()?.takeIf { it > 0 },
                hasRoute,
            )
        }
    }

    /** What is left after the workouts that are the same journey as a phone trip have been folded into it. */
    class Overlay(val trips: List<TripEntity>, val shown: List<Workout>)

    private val SLOW_MODES = setOf("walk", "run", "cycle", "other")

    /**
     * A band walk, run or ride and a phone trip that overlap for at least half of the shorter one are the same journey. The trip stays (it has the
     * places and the route you may have corrected) but takes the band's distance and speed, and its way of travel unless you set that yourself.
     */
    fun overlay(trips: List<TripEntity>, workouts: List<Workout>): Overlay {
        val replaced = HashMap<String, TripEntity>()
        val folded = HashSet<String>()
        for (w in workouts) {
            val mode = travelMode(w.type) ?: continue
            val span = w.endMs - w.startMs
            if (span <= 0L) continue
            var best: TripEntity? = null
            var bestOverlap = 0L
            for (t in trips) {
                if (t.id in replaced) continue
                if (t.mode !in SLOW_MODES && t.medianKmh > 12) continue
                val overlap = min(t.endMs, w.endMs) - max(t.startMs, w.startMs)
                if (overlap < 2 * 60_000L || overlap * 2 < min(span, t.endMs - t.startMs)) continue
                if (overlap > bestOverlap) {
                    best = t
                    bestOverlap = overlap
                }
            }
            val t = best ?: continue
            val metres = w.distanceM?.roundToInt() ?: t.distanceM
            val kmh = if (w.distanceM != null) (w.distanceM / 1000.0 / (span / 3_600_000.0)).roundToInt() else t.medianKmh
            replaced[t.id] = t.copy(distanceM = metres, medianKmh = kmh, mode = if (t.modeSource == "you") t.mode else mode)
            folded += w.id
        }
        return Overlay(trips.map { replaced[it.id] ?: it }, workouts.filter { it.id !in folded })
    }
}
