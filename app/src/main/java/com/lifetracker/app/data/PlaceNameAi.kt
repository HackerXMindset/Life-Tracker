package com.lifetracker.app.data

import android.content.Context
import androidx.core.content.edit
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/** The choices for "suggest names with AI": on or off, which key, which provider and which model. Off means the plain suggestions. */
object PlaceAiSettings {
    private const val FILE = "place_name_ai"
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun enabled(context: Context) = prefs(context).getBoolean("enabled", false)
    fun separate(context: Context) = prefs(context).getBoolean("separate", false)
    fun provider(context: Context): AiProvider =
        if (separate(context)) AiProvider.of(prefs(context).getString("provider", null)) else FoodAiSettings.provider(context)

    fun key(context: Context): String =
        if (separate(context)) prefs(context).getString("key", "").orEmpty().trim()
        else FoodAiSettings.keys(context, FoodAiSettings.provider(context), KeyUse.ASSISTANT).firstOrNull()?.key.orEmpty()

    /** The model you typed or picked, or "" when you left it to the default. */
    fun chosenModel(context: Context): String = prefs(context).getString("model", "").orEmpty().trim()

    /** The model that will be used: yours, else the provider's quick model (the Food one when the Food key is shared). */
    fun model(context: Context): String {
        val own = FoodAiSettings.modelList(chosenModel(context)).firstOrNull()
        if (own != null) return own
        return if (separate(context)) FoodAiSettings.defaultModel(provider(context)) else FoodAiSettings.modelList(FoodAiSettings.model(context)).firstOrNull().orEmpty()
    }

    /** True when AI is switched on and there is a key to use. */
    fun active(context: Context) = enabled(context) && key(context).isNotBlank()

    fun save(context: Context, enabled: Boolean, separate: Boolean, provider: AiProvider, key: String, model: String) {
        prefs(context).edit {
            putBoolean("enabled", enabled); putBoolean("separate", separate)
            putString("provider", provider.key); putString("key", key.trim()); putString("model", model.trim())
        }
    }

    /** What the last AI ordering did (worked, or why not), for the settings page. */
    fun note(context: Context): String = prefs(context).getString("note", "").orEmpty()
    fun setNote(context: Context, text: String) = prefs(context).edit { putString("note", text) }
}

/**
 * Lets an AI model put the real places found around a stop in the order you most likely visited them. The AI is only handed numbered places
 * that Google or OpenStreetMap found and may only answer with their numbers, so it cannot invent or rename a place. It also sees when and
 * for how long you stopped there, never where (no coordinates and none of your own places are sent).
 */
object PlaceNameAi {
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val client by lazy { OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).writeTimeout(30, TimeUnit.SECONDS).build() }

    /** At most this many candidates are sent. */
    const val MAX_CANDIDATES = 12

    /** When and for how long you stopped at the spot: how many visits, the hours they began and the stays in minutes. */
    class Facts(val startHours: List<Int>, val stayMinutes: List<Int>, val weekdays: List<Int>) {
        companion object {
            fun of(visits: List<PlaceVisitEntity>, nowMs: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Facts {
                val v = visits.take(12)
                return Facts(
                    v.map { Instant.ofEpochMilli(it.startMs).atZone(zone).hour },
                    v.map { (((if (it.ongoing) nowMs else it.endMs) - it.startMs) / 60_000L).toInt().coerceAtLeast(0) },
                    v.map { Instant.ofEpochMilli(it.startMs).atZone(zone).dayOfWeek.value },
                )
            }
        }
    }

    private val DAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    /** The question: numbered real places, what is known about the stop, and a strict way to answer. */
    fun prompt(candidates: List<PlaceNames.Suggestion>, facts: Facts?): String = buildString {
        append("Someone stopped near a spot and the app wants to suggest what the place is called. ")
        append("Below are real places that a map service found near the GPS point. Put the ones they most likely visited first. ")
        append("Use only the numbers given: never invent, rename or add a place. GPS drifts 30 to 50 metres, so the nearest place is not always the right one; ")
        append("think about what fits the time of day, the weekday and how long they stayed (for example a cafe at 9 am, a clinic on a weekday morning, ")
        append("a shop for a few minutes, a temple or mosque at prayer times, a hotel overnight). Return JSON only, like {\"order\":[3,1,2]}, with at most 5 numbers.\n")
        if (facts != null && facts.startHours.isNotEmpty()) {
            append("Visits to this spot: " + facts.startHours.size + ". Started at hours (24h, local): " + facts.startHours.joinToString(", ") + ". ")
            append("Stayed (minutes): " + facts.stayMinutes.joinToString(", ") + ". ")
            append("Weekdays: " + facts.weekdays.joinToString(", ") { DAYS.getOrElse(it - 1) { "?" } } + ".\n")
        }
        append("Places:\n")
        candidates.take(MAX_CANDIDATES).forEachIndexed { i, c ->
            append((i + 1).toString() + ". " + c.name + (if (c.kind.isNotEmpty()) " (" + c.kind + ")" else "") + ", " + c.distanceM.toInt() + " m away\n")
        }
    }

    /** The places in the order the AI chose (numbers that exist, once each), then the rest in their old order. Nothing is lost or added. */
    fun reorder(candidates: List<PlaceNames.Suggestion>, answer: String): List<PlaceNames.Suggestion>? {
        val start = answer.indexOf('{')
        val end = answer.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val order = runCatching { JSONObject(answer.substring(start, end + 1)).optJSONArray("order") }.getOrNull() ?: return null
        val limit = minOf(candidates.size, MAX_CANDIDATES)
        val picked = LinkedHashSet<Int>()
        for (i in 0 until order.length()) {
            val n = order.optInt(i, -1)
            if (n in 1..limit) picked += n - 1
        }
        if (picked.isEmpty()) return null
        return picked.map { candidates[it] } + candidates.filterIndexed { i, _ -> i !in picked }
    }

    /** Asks the chosen model to order [candidates]; throws an IOException that says what to do when it cannot. */
    suspend fun rank(context: Context, candidates: List<PlaceNames.Suggestion>, facts: Facts?): List<PlaceNames.Suggestion> = withContext(Dispatchers.IO) {
        val provider = PlaceAiSettings.provider(context)
        val key = PlaceAiSettings.key(context)
        if (key.isBlank()) throw IOException("Add an API key for place AI first.")
        val model = PlaceAiSettings.model(context)
        val prompt = prompt(candidates, facts)
        val request = if (provider == AiProvider.GEMINI) {
            val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                .put("generationConfig", JSONObject().put("temperature", 0.1).put("maxOutputTokens", 120))
            Request.Builder().url("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent?key=" + key)
                .post(body.toString().toRequestBody(jsonType)).build()
        } else {
            AiWire.request(provider, FoodAiSettings.baseUrl(context, provider), key, model, null, prompt, 200)
        }
        val raw = client.newCall(request).execute().use { res ->
            val text = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw IOException("AI request failed (" + res.code + "). Check the provider, key and model.")
            text
        }
        val answer = if (provider == AiProvider.GEMINI) {
            JSONObject(raw).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)?.optString("text").orEmpty()
        } else {
            AiWire.answerText(provider, raw)
        }
        reorder(candidates, answer) ?: throw IOException("The AI answer was not readable.")
    }

    /** Orders the places with AI when it is switched on and there is something to choose between; any problem keeps the plain order. */
    suspend fun orderOrKeep(context: Context, candidates: List<PlaceNames.Suggestion>, facts: Facts?): List<PlaceNames.Suggestion> {
        if (candidates.size < 2 || !PlaceAiSettings.active(context)) return candidates
        return try {
            val out = rank(context, candidates, facts)
            PlaceAiSettings.setNote(context, "Last time the AI (" + PlaceAiSettings.model(context) + ") ordered " + minOf(candidates.size, MAX_CANDIDATES) + " places")
            out
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            PlaceAiSettings.setNote(context, "AI failed, plain order used: " + (e.message ?: e.javaClass.simpleName))
            candidates
        }
    }
}
