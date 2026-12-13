package com.lifetracker.app.data

import android.content.Context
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
import kotlin.math.sqrt

/**
 * Turns short texts into lists of numbers whose closeness means closeness in meaning ("breakfast" finds "usually eats oats in the
 * morning"). Google's and OpenAI's embedding services are supported, with the first of them that has a key for the assistant. Only the
 * text of a memory fact or of your message is sent. The wire formats and the maths are plain functions so they can be tested.
 */
object AgentEmbed {
    /** The length of every vector (both services can shorten theirs): small enough to keep a few hundred facts cheaply. */
    const val DIMS = 256
    private const val BATCH = 50

    /** The providers that can embed, in the order they are tried, with the model each one uses. */
    val PROVIDERS: List<Pair<AiProvider, String>> = listOf(AiProvider.GEMINI to "gemini-embedding-001", AiProvider.OPENAI to "text-embedding-3-small")

    /** Vectors made by one provider and model; only vectors with the same [tag] can be compared. */
    class Result(val tag: String, val vectors: List<FloatArray>)

    fun tag(provider: AiProvider, model: String) = provider.key + ":" + model + ":" + DIMS

    private val client by lazy { OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS).build() }
    private val JSON = "application/json".toMediaType()

    // ---- wire formats ----

    fun geminiBody(model: String, texts: List<String>, query: Boolean): String {
        val reqs = JSONArray()
        texts.forEach { t ->
            reqs.put(
                JSONObject().put("model", "models/$model")
                    .put("content", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", t))))
                    .put("taskType", if (query) "RETRIEVAL_QUERY" else "RETRIEVAL_DOCUMENT")
                    .put("outputDimensionality", DIMS),
            )
        }
        return JSONObject().put("requests", reqs).toString()
    }

    fun parseGemini(body: String): List<FloatArray> {
        val arr = runCatching { JSONObject(body).optJSONArray("embeddings") }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).map { toFloats(arr.optJSONObject(it)?.optJSONArray("values")) }
    }

    fun openAiBody(model: String, texts: List<String>): String =
        JSONObject().put("model", model).put("input", JSONArray(texts)).put("dimensions", DIMS).toString()

    fun parseOpenAi(body: String): List<FloatArray> {
        val arr = runCatching { JSONObject(body).optJSONArray("data") }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            .sortedBy { it.optInt("index") }.map { toFloats(it.optJSONArray("embedding")) }
    }

    private fun toFloats(a: JSONArray?): FloatArray = if (a == null) FloatArray(0) else FloatArray(a.length()) { a.optDouble(it).toFloat() }

    // ---- maths ----

    /** The vector scaled to length 1, so that the dot product of two of them is their cosine. An empty or zero vector stays as it is. */
    fun normalize(v: FloatArray): FloatArray {
        var sum = 0.0
        for (x in v) sum += x * x
        if (sum <= 0.0) return v
        val n = sqrt(sum).toFloat()
        return FloatArray(v.size) { v[it] / n }
    }

    /** Cosine of two normalized vectors; 0 when their lengths differ or one is empty. */
    fun cosine(a: FloatArray, b: FloatArray): Double {
        if (a.isEmpty() || a.size != b.size) return 0.0
        var dot = 0.0
        for (i in a.indices) dot += a[i] * b[i]
        return dot
    }

    /** Vectors as text, for the small settings file: base64 of the floats. */
    fun pack(v: FloatArray): String {
        val buf = java.nio.ByteBuffer.allocate(v.size * 4)
        v.forEach { buf.putFloat(it) }
        return java.util.Base64.getEncoder().encodeToString(buf.array())
    }

    fun unpack(text: String): FloatArray {
        val bytes = runCatching { java.util.Base64.getDecoder().decode(text) }.getOrNull() ?: return FloatArray(0)
        val buf = java.nio.ByteBuffer.wrap(bytes)
        return FloatArray(bytes.size / 4) { buf.getFloat() }
    }

    // ---- the call ----

    /** True when a provider that can embed has a key for the assistant. */
    fun available(context: Context): Boolean = PROVIDERS.any { (p, _) -> FoodAiSettings.keys(context, p, KeyUse.ASSISTANT).isNotEmpty() }

    /**
     * Embeds [texts] (at most a few hundred in several requests) with the first provider that works; null when none has a key or the
     * service refuses (a used-up allowance, no network): the callers then fall back to matching by words. [query] marks a search text.
     */
    suspend fun embed(context: Context, texts: List<String>, query: Boolean): Result? = withContext(Dispatchers.IO) {
        if (texts.isEmpty()) return@withContext Result("", emptyList())
        for ((provider, model) in PROVIDERS) {
            val root = AiWire.cleanBase(FoodAiSettings.baseUrl(context, provider))
            for (key in FoodAiSettings.keys(context, provider, KeyUse.ASSISTANT)) {
                val out = ArrayList<FloatArray>()
                var ok = true
                for (chunk in texts.chunked(BATCH)) {
                    val got = try {
                        request(provider, root, model, key.key, chunk, query)
                    } catch (e: IOException) {
                        null
                    }
                    if (got == null || got.size != chunk.size || got.any { it.isEmpty() }) { ok = false; break }
                    out += got.map(::normalize)
                }
                if (ok) return@withContext Result(tag(provider, model), out)
            }
        }
        null
    }

    private fun request(provider: AiProvider, root: String, model: String, key: String, texts: List<String>, query: Boolean): List<FloatArray>? {
        val builder = if (provider == AiProvider.GEMINI) {
            Request.Builder().url("$root/models/$model:batchEmbedContents").addHeader("x-goog-api-key", key)
                .post(geminiBody(model, texts, query).toRequestBody(JSON))
        } else {
            Request.Builder().url("$root/embeddings").addHeader("Authorization", "Bearer $key")
                .post(openAiBody(model, texts).toRequestBody(JSON))
        }
        client.newCall(builder.build()).execute().use { r ->
            val body = r.body?.string().orEmpty()
            if (!r.isSuccessful) return null
            return if (provider == AiProvider.GEMINI) parseGemini(body) else parseOpenAi(body)
        }
    }
}
