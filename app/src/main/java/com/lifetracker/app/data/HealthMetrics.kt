package com.lifetracker.app.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import org.json.JSONObject

/**
 * Turns the saved Health Connect records (see [HealthArchive]) into the numbers the Health data pages show: one value per day for each
 * metric, the sleep stages of a night, the workouts and the points of a route. No Android calls, so it is all unit tested.
 */
object HcMetrics {
    enum class Agg { SUM, AVG, LAST }

    /** One thing you can look at. [window] is how many days back its card looks for a value. */
    enum class Metric(val title: String, val type: String, val unit: String, val agg: Agg, val decimals: Int, val bars: Boolean, val window: Int = 30) {
        STEPS("Steps", "StepsRecord", "steps", Agg.SUM, 0, true),
        DISTANCE("Distance", "DistanceRecord", "km", Agg.SUM, 2, true),
        ACTIVE("Active energy", "ActiveCaloriesBurnedRecord", "kcal", Agg.SUM, 0, true),
        TOTAL("Total energy", "TotalCaloriesBurnedRecord", "kcal", Agg.SUM, 0, true),
        HEART("Heart rate", "HeartRateRecord", "bpm", Agg.AVG, 0, false),
        RESTING("Resting heart rate", "RestingHeartRateRecord", "bpm", Agg.AVG, 0, false),
        HRV("Heart rate variability", "HeartRateVariabilityRmssdRecord", "ms", Agg.AVG, 0, false),
        OXYGEN("Blood oxygen", "OxygenSaturationRecord", "%", Agg.AVG, 1, false),
        BREATHING("Breathing rate", "RespiratoryRateRecord", "per min", Agg.AVG, 1, false),
        SLEEP("Sleep", "SleepSessionRecord", "h", Agg.SUM, 1, true),
        EXERCISE("Exercise", "ExerciseSessionRecord", "min", Agg.SUM, 0, true),
        FLOORS("Floors climbed", "FloorsClimbedRecord", "floors", Agg.SUM, 0, true),
        WEIGHT("Weight", "WeightRecord", "kg", Agg.LAST, 1, false, 365),
        BODY_FAT("Body fat", "BodyFatRecord", "%", Agg.LAST, 1, false, 365),
        PRESSURE("Blood pressure", "BloodPressureRecord", "mmHg", Agg.AVG, 0, false, 90),
        VO2("VO2 max", "Vo2MaxRecord", "ml/kg/min", Agg.LAST, 1, false, 365),
    }

    /** One saved record, opened up. */
    class Row(val startMs: Long, val endMs: Long, val json: JSONObject, val modifiedMs: Long = 0L)

    fun row(entity: HcRecordEntity): Row = Row(entity.startMs, entity.endMs, JSONObject(HcJson.gunzip(entity.data)), entity.modifiedMs)

    /** One reading: [v] and, for blood pressure, the lower number in [v2]. */
    class Reading(val ms: Long, val v: Double, val v2: Double? = null)

    /** One day: the [value] the metric gives for it and, for averages, the [low] and [high] of that day. [n] is how many readings made it. */
    class DayValue(val day: LocalDate, val value: Double?, val low: Double? = null, val high: Double? = null, val n: Int = 0)

    private fun num(o: JSONObject, key: String): Double? = if (o.has(key) && !o.isNull(key)) o.optDouble(key).takeIf { !it.isNaN() } else null

    /** The readings in one record. Heart rate gives one per sample; the rest give one. Sleep counts on the day you woke. */
    fun readings(metric: Metric, r: Row): List<Reading> {
        val j = r.json
        fun one(v: Double?, at: Long = r.startMs, v2: Double? = null) = if (v == null) emptyList() else listOf(Reading(at, v, v2))
        return when (metric) {
            Metric.STEPS -> one(num(j, "count"))
            Metric.DISTANCE -> one(num(j, "distance")?.div(1000.0))
            Metric.ACTIVE, Metric.TOTAL -> one(num(j, "energy"))
            Metric.HEART -> {
                val s = j.optJSONArray("samples") ?: return emptyList()
                (0 until s.length()).mapNotNull { i ->
                    val o = s.optJSONObject(i) ?: return@mapNotNull null
                    val bpm = num(o, "beatsPerMinute") ?: return@mapNotNull null
                    val t = o.optString("time").let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: r.startMs
                    Reading(t, bpm)
                }
            }
            Metric.RESTING -> one(num(j, "beatsPerMinute"))
            Metric.HRV -> one(num(j, "heartRateVariabilityMillis"))
            Metric.OXYGEN -> one(num(j, "percentage"))
            Metric.BREATHING -> one(num(j, "rate"))
            Metric.SLEEP -> one(sleep(r).asleepMin / 60.0, r.endMs)
            Metric.EXERCISE -> one(((r.endMs - r.startMs) / 60_000.0))
            Metric.FLOORS -> one(num(j, "floors"))
            Metric.WEIGHT -> one(num(j, "weight")?.div(1000.0))
            Metric.BODY_FAT -> one(num(j, "percentage"))
            Metric.PRESSURE -> one(num(j, "systolic"), r.startMs, num(j, "diastolic"))
            Metric.VO2 -> one(num(j, "vo2MillilitersPerMinuteKilogram"))
        }
    }

    /** One value per day, from [first] to [last] (both included), for the records given. Days with nothing have a null value. */
    fun daily(metric: Metric, rows: List<Row>, zone: ZoneId, first: LocalDate, last: LocalDate): List<DayValue> {
        if (metric == Metric.SLEEP) return dailySleep(rows, zone, first, last)
        val byDay = HashMap<LocalDate, MutableList<Reading>>()
        rows.forEach { r ->
            readings(metric, r).forEach { rd ->
                val d = Instant.ofEpochMilli(rd.ms).atZone(zone).toLocalDate()
                if (!d.isBefore(first) && !d.isAfter(last)) byDay.getOrPut(d) { ArrayList() } += rd
            }
        }
        val out = ArrayList<DayValue>()
        var d = first
        while (!d.isAfter(last)) {
            val list = byDay[d]
            out += if (list.isNullOrEmpty()) {
                DayValue(d, null)
            } else when (metric.agg) {
                Agg.SUM -> DayValue(d, list.sumOf { it.v }, n = list.size)
                Agg.AVG -> {
                    // Blood pressure: the top number is the value; the bottom number rides in low.
                    if (metric == Metric.PRESSURE) {
                        val dia = list.mapNotNull { it.v2 }
                        DayValue(d, list.map { it.v }.average(), low = dia.takeIf { it.isNotEmpty() }?.average(), n = list.size)
                    } else {
                        DayValue(d, list.map { it.v }.average(), list.minOf { it.v }, list.maxOf { it.v }, list.size)
                    }
                }
                Agg.LAST -> DayValue(d, list.maxByOrNull { it.ms }!!.v, n = list.size)
            }
            d = d.plusDays(1)
        }
        return out
    }

    /** The newest day that has a value, or null. */
    fun latest(days: List<DayValue>): DayValue? = days.lastOrNull { it.value != null }

    /** Whole-range numbers for the detail page: average of the days that have data, the best and the worst. */
    class Stats(val average: Double, val min: Double, val max: Double, val daysWithData: Int)

    fun stats(days: List<DayValue>): Stats? {
        val v = days.mapNotNull { it.value }
        if (v.isEmpty()) return null
        return Stats(v.average(), v.min(), v.max(), v.size)
    }

    // ---- Sleep ----

    /** Minutes of one night: asleep in all, deep, REM, light, awake. With no stages kept, the whole session counts as asleep. */
    class Sleep(val asleepMin: Double, val deepMin: Double, val remMin: Double, val lightMin: Double, val awakeMin: Double, val hasStages: Boolean)

    fun sleep(r: Row): Sleep {
        val stages = r.json.optJSONArray("stages")
        if (stages == null || stages.length() == 0) return Sleep((r.endMs - r.startMs) / 60_000.0, 0.0, 0.0, 0.0, 0.0, false)
        var deep = 0.0
        var rem = 0.0
        var light = 0.0
        var other = 0.0
        var awake = 0.0
        for (i in 0 until stages.length()) {
            val s = stages.optJSONObject(i) ?: continue
            val a = runCatching { Instant.parse(s.optString("startTime")).toEpochMilli() }.getOrNull() ?: continue
            val b = runCatching { Instant.parse(s.optString("endTime")).toEpochMilli() }.getOrNull() ?: continue
            val min = (b - a) / 60_000.0
            when (s.optInt("stage")) {
                5 -> deep += min
                6 -> rem += min
                4 -> light += min
                2 -> other += min
                1, 3, 7 -> awake += min
            }
        }
        return Sleep(deep + rem + light + other, deep, rem, light, awake, true)
    }

    // ---- Nights ----

    /** One stretch of one stage. Stages: 1 awake, 2 asleep (no detail), 4 light, 5 deep, 6 REM. */
    class Seg(val startMs: Long, val endMs: Long, val stage: Int)

    /**
     * One night, worked out minute by minute so that sessions which repeat or overlap (Health Sync can write the same night more than once)
     * are never counted twice. Where two records cover the same minute the one saved last wins.
     */
    class Night(val startMs: Long, val endMs: Long, private val minutes: ByteArray) {
        val segments: List<Seg> by lazy {
            val out = ArrayList<Seg>()
            var i = 0
            while (i < minutes.size) {
                val st = minutes[i].toInt()
                var j = i
                while (j < minutes.size && minutes[j].toInt() == st) j++
                if (st != 0) out += Seg(startMs + i * 60_000L, startMs + j * 60_000L, st)
                i = j
            }
            out
        }
        private fun count(vararg stages: Int): Double = minutes.count { it.toInt() in stages }.toDouble()
        val deepMin: Double get() = count(5)
        val remMin: Double get() = count(6)
        val lightMin: Double get() = count(4, 2)
        val awakeMin: Double get() = count(1)
        val asleepMin: Double get() = deepMin + remMin + lightMin
        val hasStages: Boolean get() = count(4, 5, 6) > 0

        /** How many times you were awake in the middle of the night (not before falling asleep, not after the last sleep). */
        val wakeCount: Int by lazy {
            val segs = segments
            val first = segs.indexOfFirst { it.stage != 1 }
            val last = segs.indexOfLast { it.stage != 1 }
            if (first < 0 || last < 0) 0 else segs.subList(first, last + 1).count { it.stage == 1 }
        }
    }

    /** "deep 2h 40m, light 4h 26m, REM 2h 01m, woke 3 times" for a night with stages, else empty. */
    fun nightDetail(n: Night): String {
        if (!n.hasStages) return ""
        val woke = when (n.wakeCount) {
            0 -> "no wake-ups"
            1 -> "woke once"
            else -> "woke ${n.wakeCount} times"
        }
        return "deep ${duration(n.deepMin)}, light ${duration(n.lightMin)}, REM ${duration(n.remMin)}, $woke"
    }

    private fun normStage(s: Int): Int = when (s) {
        1, 3, 7 -> 1
        4, 5, 6 -> s
        else -> 2
    }

    /** Groups sleep sessions into nights (a gap of more than an hour starts a new one, so a nap is its own) and builds each. Newest last. */
    fun nights(rows: List<Row>): List<Night> {
        val sessions = rows.sortedBy { it.startMs }
        val clusters = ArrayList<MutableList<Row>>()
        var clusterEnd = Long.MIN_VALUE
        sessions.forEach { r ->
            if (clusters.isEmpty() || r.startMs > clusterEnd + 60 * 60_000L) {
                clusters += mutableListOf(r)
                clusterEnd = r.endMs
            } else {
                clusters.last() += r
                clusterEnd = maxOf(clusterEnd, r.endMs)
            }
        }
        return clusters.mapNotNull { c ->
            val start = c.minOf { it.startMs }
            val end = c.maxOf { it.endMs }
            if (end <= start) return@mapNotNull null
            val arr = ByteArray(((end - start) / 60_000L).toInt() + 1)
            fun paint(a: Long, b: Long, stage: Int) {
                val i0 = ((a - start) / 60_000L).toInt().coerceIn(0, arr.size)
                val i1 = ((b - start) / 60_000L).toInt().coerceIn(0, arr.size)
                for (i in i0 until i1) arr[i] = stage.toByte()
            }
            c.sortedBy { it.modifiedMs }.forEach { r ->
                val stages = r.json.optJSONArray("stages")
                if (stages == null || stages.length() == 0) {
                    paint(r.startMs, r.endMs, 2)
                } else {
                    for (i in 0 until stages.length()) {
                        val st = stages.optJSONObject(i) ?: continue
                        val a = runCatching { Instant.parse(st.optString("startTime")).toEpochMilli() }.getOrNull() ?: continue
                        val b = runCatching { Instant.parse(st.optString("endTime")).toEpochMilli() }.getOrNull() ?: continue
                        paint(a, b, normStage(st.optInt("stage")))
                    }
                }
            }
            Night(start, end, arr)
        }
    }

    private fun dailySleep(rows: List<Row>, zone: ZoneId, first: LocalDate, last: LocalDate): List<DayValue> {
        val byDay = HashMap<LocalDate, MutableList<Night>>()
        nights(rows).forEach { n -> byDay.getOrPut(Instant.ofEpochMilli(n.endMs).atZone(zone).toLocalDate()) { ArrayList() } += n }
        val out = ArrayList<DayValue>()
        var d = first
        while (!d.isAfter(last)) {
            val list = byDay[d]
            out += if (list.isNullOrEmpty()) DayValue(d, null) else DayValue(d, list.sumOf { it.asleepMin } / 60.0, n = list.size)
            d = d.plusDays(1)
        }
        return out
    }

    // ---- Workouts ----

    class Workout(val id: String, val title: String, val type: Int, val startMs: Long, val endMs: Long)

    fun workout(id: String, r: Row): Workout {
        val t = r.json.optString("title").takeIf { it.isNotBlank() && it != "null" }
        val type = r.json.optInt("exerciseType", 0)
        return Workout(id, t ?: exerciseName(type), type, r.startMs, r.endMs)
    }

    /** "Walking" for 79 and so on, taken from Health Connect's own list so the names stay right. */
    fun exerciseName(type: Int): String {
        val raw = runCatching {
            val map = Class.forName("androidx.health.connect.client.records.ExerciseSessionRecord").getField("EXERCISE_TYPE_INT_TO_STRING_MAP").get(null) as Map<*, *>
            map[type] as? String
        }.getOrNull() ?: return "Workout"
        return raw.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }

    // ---- Routes ----

    class RoutePoint(val ms: Long, val lat: Double, val lng: Double, val altitude: Double?)

    fun route(json: String): List<RoutePoint> {
        val arr = runCatching { JSONObject(json).optJSONArray("route") }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val lat = num(o, "latitude") ?: return@mapNotNull null
            val lng = num(o, "longitude") ?: return@mapNotNull null
            val ms = runCatching { Instant.parse(o.optString("time")).toEpochMilli() }.getOrDefault(0L)
            RoutePoint(ms, lat, lng, num(o, "altitude"))
        }
    }

    fun routeMeters(points: List<RoutePoint>): Double {
        var sum = 0.0
        for (i in 1 until points.size) sum += haversine(points[i - 1], points[i])
        return sum
    }

    /** Metres climbed along the route (small wobbles under 1 m are ignored). */
    fun routeClimb(points: List<RoutePoint>): Double {
        var up = 0.0
        var ref: Double? = null
        for (p in points) {
            val a = p.altitude ?: continue
            val r0 = ref
            if (r0 == null) ref = a
            else if (a - r0 >= 1.0) { up += a - r0; ref = a }
            else if (r0 - a >= 1.0) ref = a
        }
        return up
    }

    private fun haversine(a: RoutePoint, b: RoutePoint): Double {
        val r = 6_371_000.0
        val p1 = Math.toRadians(a.lat)
        val p2 = Math.toRadians(b.lat)
        val dp = p2 - p1
        val dl = Math.toRadians(b.lng - a.lng)
        val h = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
        return 2 * r * atan2(sqrt(h), sqrt(1 - h))
    }

    // ---- Text ----

    fun format(value: Double, decimals: Int): String =
        if (decimals <= 0) java.text.NumberFormat.getIntegerInstance().format(Math.round(value)) else String.format(java.util.Locale.US, "%.${decimals}f", value)

    /** 125 minutes as "2h 05m". */
    fun duration(minutes: Double): String {
        val m = Math.round(minutes).toInt()
        return if (m >= 60) "${m / 60}h ${"%02d".format(m % 60)}m" else "${m}m"
    }
}
