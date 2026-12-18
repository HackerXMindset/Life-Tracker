package com.lifetracker.app.data

import android.content.Context
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * What the assistant can read from the band's data saved on the Health data page (heart rate, resting heart rate, heart rate variability,
 * blood oxygen, breathing, active energy, exercise, sleep stages, workouts). Everything is worked out here from the saved records, so the
 * assistant explains numbers it was given and never makes them up.
 */
object AgentHealth {
    /** The metric keys a "series" lookup can take from the band, and what each one is. */
    val SERIES: Map<String, HcMetrics.Metric> = mapOf(
        "hr_avg" to HcMetrics.Metric.HEART,
        "hr_resting" to HcMetrics.Metric.RESTING,
        "hrv" to HcMetrics.Metric.HRV,
        "spo2" to HcMetrics.Metric.OXYGEN,
        "workout_min" to HcMetrics.Metric.EXERCISE,
        "active_kcal" to HcMetrics.Metric.ACTIVE,
    )

    const val EMPTY = "Nothing from the band is saved yet. It appears once Health Connect is allowed on Stats → Health data and has synced."

    /** The metrics the "health" lookup reports, in this order. */
    private val SHOWN = listOf(
        HcMetrics.Metric.RESTING, HcMetrics.Metric.HEART, HcMetrics.Metric.HRV, HcMetrics.Metric.OXYGEN,
        HcMetrics.Metric.BREATHING, HcMetrics.Metric.ACTIVE, HcMetrics.Metric.EXERCISE,
    )

    /** Heart samples are many, so a long period is cut to its most recent days. */
    const val MAX_HEART_DAYS = 60L

    /** "Resting heart rate: average 58 bpm, lowest 54, highest 63, on 12 days." or "... no data". */
    fun metricLine(title: String, unit: String, decimals: Int, stats: HcMetrics.Stats?): String =
        if (stats == null) {
            "$title: no data in this period."
        } else {
            "$title: average ${HcMetrics.format(stats.average, decimals)} $unit, lowest ${HcMetrics.format(stats.min, decimals)}, highest ${HcMetrics.format(stats.max, decimals)}, " +
                "on ${stats.daysWithData} day${if (stats.daysWithData == 1) "" else "s"}."
        }

    fun workoutLine(date: LocalDate, title: String, minutes: Double, avgHr: Double?): String =
        "$date $title ${HcMetrics.duration(minutes)}" + (avgHr?.let { ", average ${Math.round(it)} bpm" } ?: "")

    private fun clipFrom(from: LocalDate, to: LocalDate, metric: HcMetrics.Metric): LocalDate =
        if (metric == HcMetrics.Metric.HEART && to.toEpochDay() - from.toEpochDay() > MAX_HEART_DAYS) to.minusDays(MAX_HEART_DAYS) else from

    private suspend fun days(context: Context, metric: HcMetrics.Metric, from: LocalDate, to: LocalDate): List<HcMetrics.DayValue> {
        val zone = ZoneId.systemDefault()
        val last = if (to.isAfter(LocalDate.now())) LocalDate.now() else to
        val first = clipFrom(from, last, metric)
        val dao = AppDatabase.get(context).hcDao()
        val rows = dao.range(metric.type, first.atStartOfDay(zone).toInstant().toEpochMilli(), last.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
            .map { HcMetrics.row(it) }
        return HcMetrics.daily(metric, rows, zone, first, last)
    }

    /** One band metric as a daily series for the analysis, as date to value. */
    suspend fun series(context: Context, key: String, from: LocalDate, to: LocalDate): Map<String, Double> {
        val metric = SERIES[key] ?: return emptyMap()
        return days(context, metric, from, to).filter { it.value != null && it.value > 0.0 }.associate { it.day.toString() to it.value!! }
    }

    suspend fun report(context: Context, fromText: String, toText: String): String {
        val from = LocalDate.parse(fromText)
        val to = LocalDate.parse(toText)
        val zone = ZoneId.systemDefault()
        val db = AppDatabase.get(context)
        val dao = db.hcDao()
        val fromMs = from.atStartOfDay(zone).toInstant().toEpochMilli()
        val toMs = to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val out = StringBuilder("BAND HEALTH $fromText to $toText:")
        var any = false
        for (m in SHOWN) {
            val stats = HcMetrics.stats(days(context, m, from, to))
            if (stats != null) any = true
            val note = if (m == HcMetrics.Metric.HEART && to.toEpochDay() - from.toEpochDay() > MAX_HEART_DAYS) " (last $MAX_HEART_DAYS days only)" else ""
            out.append('\n').append(metricLine(m.title, m.unit, m.decimals, stats)).append(note)
        }

        val nights = HcMetrics.nights(dao.overlapping("SleepSessionRecord", fromMs, toMs).map { HcMetrics.row(it) })
            .filter { it.asleepMin >= 120 && it.hasStages }
        if (nights.isNotEmpty()) {
            any = true
            fun avg(f: (HcMetrics.Night) -> Double) = nights.map(f).average()
            out.append("\nSleep stages over ${nights.size} night${if (nights.size == 1) "" else "s"} with stages, average per night: ")
                .append("asleep ${HcMetrics.duration(avg { it.asleepMin })}, deep ${HcMetrics.duration(avg { it.deepMin })}, REM ${HcMetrics.duration(avg { it.remMin })}, ")
                .append("light ${HcMetrics.duration(avg { it.lightMin })}, awake ${HcMetrics.duration(avg { it.awakeMin })}, woke ${"%.1f".format(java.util.Locale.US, nights.map { it.wakeCount }.average())} times.")
        }

        val sessions = dao.range("ExerciseSessionRecord", fromMs, toMs)
        if (sessions.isNotEmpty()) {
            any = true
            val heart = dao.range("HeartRateRecord", fromMs - 3_600_000L, toMs).map { HcMetrics.row(it) }
            out.append("\nWorkouts (${sessions.size}), newest first:")
            for (e in sessions.sortedByDescending { it.startMs }.take(30)) {
                val w = HcMetrics.workout(e.id, HcMetrics.row(e))
                val bpm = heart.flatMap { HcMetrics.readings(HcMetrics.Metric.HEART, it) }.filter { it.ms in w.startMs..w.endMs }.map { it.v }
                val date = Instant.ofEpochMilli(w.startMs).atZone(zone).toLocalDate()
                out.append("\n- ").append(workoutLine(date, w.title, (w.endMs - w.startMs) / 60_000.0, bpm.takeIf { it.isNotEmpty() }?.average()))
            }
        }
        return if (any) out.toString() else "BAND HEALTH $fromText to $toText: nothing saved for these days. " + EMPTY
    }
}
