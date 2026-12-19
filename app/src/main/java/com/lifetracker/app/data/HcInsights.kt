package com.lifetracker.app.data

import java.time.LocalDate
import kotlin.math.abs

/**
 * The latest day of a reading set against your own usual (the average of the 28 days before it). No score and no verdict, only the
 * difference, because what is good depends on you. No Android in it, so it can be tested.
 */
object HcInsights {
    class Usual(val metric: HcMetrics.Metric, val day: LocalDate, val value: Double, val usual: Double, val daysUsed: Int)

    /** Fewer earlier days than this and "usual" would be a guess. */
    const val MIN_DAYS = 7
    const val SPAN = 28

    /** Metrics worth comparing with your usual, in this order. */
    val SHOWN = listOf(
        HcMetrics.Metric.RESTING, HcMetrics.Metric.HRV, HcMetrics.Metric.SLEEP, HcMetrics.Metric.OXYGEN, HcMetrics.Metric.BREATHING,
    )

    fun usual(metric: HcMetrics.Metric, days: List<HcMetrics.DayValue>): Usual? {
        val withData = days.filter { it.value != null }.sortedBy { it.day }
        if (withData.size < MIN_DAYS + 1) return null
        val last = withData.last()
        val earlier = withData.dropLast(1).takeLast(SPAN).map { it.value!! }
        return Usual(metric, last.day, last.value!!, earlier.average(), earlier.size)
    }

    /** "58 bpm, 3 lower than usual (61)" or "about your usual (61)". */
    fun phrase(u: Usual): String {
        val m = u.metric
        val diff = u.value - u.usual
        val usualText = HcMetrics.format(u.usual, m.decimals)
        val valueText = HcMetrics.format(u.value, m.decimals) + " " + m.unit
        val step = Math.pow(10.0, -m.decimals.toDouble())
        val small = abs(diff) < maxOf(abs(u.usual) * 0.02, step / 2)
        if (small) return "$valueText, about your usual ($usualText)"
        val amount = HcMetrics.format(abs(diff), m.decimals)
        return "$valueText, $amount ${if (diff > 0) "higher" else "lower"} than usual ($usualText)"
    }
}
