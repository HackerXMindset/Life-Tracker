package com.lifetracker.app.data

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** The models a provider offers right now, read from the provider with the key, so names never have to be typed from memory. */
object AiModels {
    class Entry(val id: String, val name: String)

    private val client by lazy {
        OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    }

    private val NOT_CHAT = listOf("embed", "whisper", "tts", "transcribe", "moderation", "guard", "rerank", "dall-e", "imagen", "-image", "image-", "speech", "audio", "realtime", "ocr", "veo", "lyria", "aqa")

    /** Whether a model id looks like one that answers chat (not an embedding, speech, image or safety model). */
    fun isChatLike(id: String): Boolean = NOT_CHAT.none { it in id.lowercase() }

    /** The models of one answer, and the token for the next page (Gemini only), or null. */
    fun parse(provider: AiProvider, body: String): Pair<List<Entry>, String?> {
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList<Entry>() to null
        if (provider.style == AiStyle.GEMINI) {
            val list = root.optJSONArray("models") ?: return emptyList<Entry>() to null
            val out = ArrayList<Entry>()
            for (i in 0 until list.length()) {
                val m = list.optJSONObject(i) ?: continue
                val methods = m.optJSONArray("supportedGenerationMethods")
                val canChat = methods != null && (0 until methods.length()).any { methods.optString(it) == "generateContent" }
                val id = m.optString("name").removePrefix("models/")
                if (canChat && id.isNotEmpty()) out += Entry(id, m.optString("displayName").ifBlank { id })
            }
            return out to root.optString("nextPageToken").ifBlank { null }
        }
        val list = root.optJSONArray("data") ?: return emptyList<Entry>() to null
        val out = ArrayList<Entry>()
        for (i in 0 until list.length()) {
            val m = list.optJSONObject(i) ?: continue
            val id = m.optString("id")
            if (id.isNotEmpty()) out += Entry(id, m.optString("display_name").ifBlank { id })
        }
        return out to null
    }

    /** Asks [provider] at [base] for its list of models with [key]. */
    suspend fun fetch(provider: AiProvider, base: String, key: String): List<Entry> = withContext(Dispatchers.IO) {
        val root = AiWire.cleanBase(base.ifBlank { provider.base })
        if (root.isEmpty()) throw PhotoAiException("Type the web address of your provider first.")
        if (key.isBlank()) throw PhotoAiException("Paste the key first: the list comes from the provider.")
        val all = ArrayList<Entry>()
        var token: String? = null
        var pages = 0
        do {
            val url = try {
                "$root/models".toHttpUrl().newBuilder().apply {
                    if (provider.style == AiStyle.GEMINI) addQueryParameter("pageSize", "200")
                    if (provider.style == AiStyle.ANTHROPIC) addQueryParameter("limit", "100")
                    token?.let { addQueryParameter("pageToken", it) }
                }.build()
            } catch (e: IllegalArgumentException) {
                throw PhotoAiException("That web address does not look right.")
            }
            val builder = Request.Builder().url(url).get()
            when (provider.style) {
                AiStyle.GEMINI -> builder.addHeader("x-goog-api-key", key.trim())
                AiStyle.ANTHROPIC -> builder.addHeader("x-api-key", key.trim()).addHeader("anthropic-version", AiWire.ANTHROPIC_VERSION)
                AiStyle.OPENAI -> builder.addHeader("Authorization", "Bearer " + key.trim())
            }
            val (code, body) = try {
                client.newCall(builder.build()).execute().use { it.code to it.body?.string().orEmpty() }
            } catch (e: IOException) {
                throw PhotoAiException("Could not reach ${provider.company}. Check the internet and try again.", offline = true)
            }
            if (code !in 200..299) throw AiWire.failure(provider, code, body, "")
            val (entries, next) = parse(provider, body)
            all += entries
            token = next
            pages++
        } while (token != null && pages < 5)
        if (all.isEmpty()) throw PhotoAiException("${provider.company} sent an empty list.")
        all.distinctBy { it.id }.sortedBy { it.id.lowercase() }
    }

    /** The entries whose id or name has every word of [query]; with [chatOnly] the embedding, speech and image models are left out. */
    fun filter(all: List<Entry>, query: String, chatOnly: Boolean): List<Entry> {
        val words = query.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return all.filter { e ->
            (!chatOnly || isChatLike(e.id)) && words.all { it in e.id.lowercase() || it in e.name.lowercase() }
        }
    }
}
