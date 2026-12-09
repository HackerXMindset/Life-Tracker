package com.lifetracker.app.data

import android.content.Context
import androidx.core.content.edit
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

object TravelAiSettings {
    private const val FILE = "travel_mode_ai"
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    fun enabled(context: Context) = prefs(context).getBoolean("enabled", false)
    fun separate(context: Context) = prefs(context).getBoolean("separate", false)
    fun provider(context: Context): AiProvider = AiProvider.of(prefs(context).getString("provider", null))
    fun key(context: Context): String = if (separate(context)) prefs(context).getString("key", "").orEmpty().trim() else FoodAiSettings.key(context)
    fun model(context: Context): String = if (separate(context)) prefs(context).getString("model", "").orEmpty().trim().ifEmpty { FoodAiSettings.defaultModel(provider(context)) } else FoodAiSettings.model(context)
    fun save(context: Context, enabled: Boolean, separate: Boolean, provider: AiProvider, key: String, model: String) {
        prefs(context).edit {
            putBoolean("enabled", enabled); putBoolean("separate", separate)
            putString("provider", provider.key); putString("key", key.trim()); putString("model", model.trim())
        }
    }
}

object TravelModeAi {
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val client by lazy { OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS).writeTimeout(30, TimeUnit.SECONDS).build() }
    private val allowed = TripModes.list.map { it.id }.toSet()

    suspend fun guess(context: Context, trip: TripEntity, points: List<TripPointEntity>, fromName: String, toName: String): String =
        withContext(Dispatchers.IO) {
            if (!TravelAiSettings.enabled(context)) throw IOException("AI travel guessing is turned off in AI settings.")
            val separate = TravelAiSettings.separate(context)
            val provider = if (separate) TravelAiSettings.provider(context) else FoodAiSettings.provider(context)
            val key = TravelAiSettings.key(context)
            if (key.isBlank()) throw IOException("Add an API key in AI settings before asking AI to guess.")
            val model = TravelAiSettings.model(context)
            val features = TripFeatures.of(points)
            val activity = TripModes.parseActivity(trip.activity)
            val prompt = buildString {
                append("Classify the transport mode. Return JSON only: {\"mode\":\"one_id\"}. Choose exactly one id from: ")
                append(allowed.joinToString(", "))
                append(". Use vehicle if the exact type is unclear. From: " + fromName.ifBlank { "unknown" } + ". To: " + toName.ifBlank { "unknown" } + ". ")
                append("Distance " + trip.distanceM + " metres; duration " + ((trip.endMs-trip.startMs)/1000) + " seconds; median speed " + trip.medianKmh + " km/h; top speed " + trip.topKmh + " km/h. ")
                append("Android activity durations in ms: " + activity + ". Readings: " + points.size + ". ")
                if (features != null) append("GPS features: moving median " + features.movingMedianKmh + " km/h; p95 " + features.p95Kmh + " km/h; steadiness " + features.steadiness + "; stop share " + features.stopShare + "; stops " + features.stops + "; longest stop " + features.longestStopS + " seconds; acceleration " + features.meanAccel + "; straightness " + features.straightness + ". ")
                append("Consider Indian transport including auto-rickshaw, bus, metro, train, scooter and motorbike. Do not invent evidence.")
            }
            val request = if (provider == AiProvider.GEMINI) {
                val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                    .put("generationConfig", JSONObject().put("temperature", 0.1).put("maxOutputTokens", 120))
                Request.Builder().url("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent?key=" + key)
                    .post(body.toString().toRequestBody(jsonType)).build()
            } else {
                val body = JSONObject().put("model", model).put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
                    .put("temperature", 0.1).put("max_tokens", 120)
                OpenRouterAi.request("/chat/completions", key).post(body.toString().toRequestBody(jsonType)).build()
            }
            val response = client.newCall(request).execute()
            val raw = response.use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) throw IOException("AI request failed (" + res.code + "). Check Travel Mode AI provider, key and model.")
                body
            }
            val answer = if (provider == AiProvider.GEMINI) {
                JSONObject(raw).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)?.optString("text").orEmpty()
            } else OpenRouterAi.answerText(raw)
            val start = answer.indexOf('{'); val end = answer.lastIndexOf('}')
            if (start < 0 || end <= start) throw IOException("AI returned an unreadable answer. Try again.")
            val mode = JSONObject(answer.substring(start, end + 1)).optString("mode").trim().lowercase()
            if (mode !in allowed) throw IOException("AI returned an unsupported travel mode. Try again.")
            mode
        }
}
