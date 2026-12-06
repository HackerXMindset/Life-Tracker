package com.lifetracker.app.data

import java.util.Locale
import org.json.JSONObject

/** Small readers for the arguments the model sends, shared by the assistant's tools. */

internal fun agentNum(n: Double): String = if (n == Math.rint(n) && Math.abs(n) < 1e9) n.toLong().toString() else String.format(Locale.ROOT, "%.2f", n)

/** The text under [key], trimmed; "" when it is missing or null. */
internal fun JSONObject.text(key: String): String = if (isNull(key)) "" else optString(key).trim().takeIf { it != "null" }.orEmpty()

/** The number under [key] (a numeric string is fine), or null when it is missing or not a number. */
internal fun JSONObject.number(key: String): Double? = if (!has(key) || isNull(key)) null else optDouble(key, Double.NaN).takeIf { it.isFinite() }

/** A list of words: a JSON array, or one comma-separated string. */
internal fun JSONObject.list(key: String): List<String> {
    val arr = optJSONArray(key) ?: return text(key).split(',').map { it.trim() }.filter { it.isNotEmpty() }
    return (0 until arr.length()).map { arr.optString(it).trim() }.filter { it.isNotEmpty() }
}

/** A yes/no under [key]: true/false, "yes"/"no", "on"/"off"; null when it is not there. */
internal fun JSONObject.flag(key: String): Boolean? {
    if (!has(key) || isNull(key)) return null
    val v = opt(key)
    if (v is Boolean) return v
    return when (v.toString().trim().lowercase(Locale.ROOT)) {
        "true", "yes", "on", "1" -> true
        "false", "no", "off", "0" -> false
        else -> null
    }
}
