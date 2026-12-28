package com.lifetracker.app.data

import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

/**
 * Which key and model pairs are resting. A pair whose allowance ran out is skipped for a while instead of wasting a call, and a key
 * that was refused or has no credit is skipped for hours. It lives only while the app runs: a fresh start tries everything again.
 */
object AiHealth {
    private val until = ConcurrentHashMap<String, Long>()

    private const val MINUTE = 60_000L
    private const val KEY_REST = 6 * 60 * MINUTE

    private fun id(provider: AiProvider, key: String, model: String) = provider.key + "|" + key.trim().takeLast(10) + key.trim().length + "|" + model.trim().lowercase()

    /** Rests one model of one key until [untilMs]. */
    fun restModel(provider: AiProvider, key: String, model: String, untilMs: Long) {
        until[id(provider, key, model)] = untilMs
    }

    /** Rests a whole key (it was refused, or has no credit) for hours. */
    fun restKey(provider: AiProvider, key: String, nowMs: Long = System.currentTimeMillis()) {
        until[id(provider, key, "*")] = nowMs + KEY_REST
    }

    /** When this model of this key is usable again, or 0 when it is usable now. */
    fun backAt(provider: AiProvider, key: String, model: String, nowMs: Long = System.currentTimeMillis()): Long {
        val at = maxOf(until[id(provider, key, model)] ?: 0L, until[id(provider, key, "*")] ?: 0L)
        return if (at > nowMs) at else 0L
    }

    fun resting(provider: AiProvider, key: String, model: String, nowMs: Long = System.currentTimeMillis()): Boolean = backAt(provider, key, model, nowMs) > 0L

    /** Forgets all rests (a key was just changed, or the person pressed Try again). */
    fun clear() = until.clear()

    /** How long a busy answer should rest the pair: to the next midnight in California for a daily allowance (Google counts days that way), otherwise a minute and a half. */
    fun coolFor(body: String, nowMs: Long = System.currentTimeMillis()): Long {
        val low = body.lowercase()
        val daily = listOf("perday", "per day", "daily", "rpd", "requests per day").any { it in low }
        return if (daily) nextPacificMidnight(nowMs) - nowMs else 90_000L
    }

    /** The next midnight in California, in epoch milliseconds. */
    fun nextPacificMidnight(nowMs: Long): Long =
        Instant.ofEpochMilli(nowMs).atZone(ZoneId.of("America/Los_Angeles")).toLocalDate().plusDays(1)
            .atStartOfDay(ZoneId.of("America/Los_Angeles")).toInstant().toEpochMilli()

    /** "in 5 min", "in 3 h" for the message that says when something is back. */
    fun inText(ms: Long): String = when {
        ms < 90_000L -> "in a minute"
        ms < 90 * MINUTE -> "in " + Math.round(ms / MINUTE.toDouble()) + " min"
        else -> "in " + Math.round(ms / (60 * MINUTE).toDouble()) + " h"
    }
}
