package com.lifetracker.app.data

import java.time.Instant
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * When you usually fall asleep and wake up. Clock times go round (23:50 and 00:10 are twenty minutes apart), so the average
 * is taken on the circle, not as a plain mean of minutes after midnight.
 */
object SleepSchedule {
    /** Fewest nights before a schedule is worth showing. */
    const val MIN_NIGHTS = 5

    private const val DAY = 1440

    class Schedule(
        val bedMinute: Int,
        val wakeMinute: Int,
        /** On average, how far each night's bedtime was from the usual one, in minutes. */
        val bedSpreadMin: Int,
        val wakeSpreadMin: Int,
        val nights: Int,
    )

    private fun minuteOfDay(ms: Long, zone: ZoneId): Int {
        val t = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime()
        return t.hour * 60 + t.minute
    }

    private fun circularMean(values: List<Int>): Int {
        val x = values.sumOf { cos(it * 2 * PI / DAY) }
        val y = values.sumOf { sin(it * 2 * PI / DAY) }
        val angle = atan2(y, x)
        return (((angle * DAY / (2 * PI)).roundToInt() % DAY) + DAY) % DAY
    }

    private fun gap(a: Int, b: Int): Int {
        val d = abs(a - b) % DAY
        return minOf(d, DAY - d)
    }

    fun of(nights: List<SleepNightEntity>, zone: ZoneId): Schedule? {
        val used = nights.filter { it.source != SleepStats.SKIPPED && SleepStats.minutes(it) > 0 && it.endMs > it.startMs }
        if (used.size < MIN_NIGHTS) return null
        val beds = used.map { minuteOfDay(it.startMs, zone) }
        val wakes = used.map { minuteOfDay(it.endMs, zone) }
        val bed = circularMean(beds)
        val wake = circularMean(wakes)
        return Schedule(bed, wake, beds.map { gap(it, bed) }.average().roundToInt(), wakes.map { gap(it, wake) }.average().roundToInt(), used.size)
    }

    fun clock(minute: Int): String = "%02d:%02d".format(minute / 60, minute % 60)

    fun text(s: Schedule): String {
        val spread = maxOf(s.bedSpreadMin, s.wakeSpreadMin)
        val how = when {
            spread <= 20 -> "Very regular."
            spread <= 45 -> "Fairly regular."
            else -> "It moves around: about ${s.bedSpreadMin} minutes at bedtime and ${s.wakeSpreadMin} in the morning."
        }
        return "Usually asleep around ${clock(s.bedMinute)} and up around ${clock(s.wakeMinute)}, over ${s.nights} nights. $how"
    }
}
