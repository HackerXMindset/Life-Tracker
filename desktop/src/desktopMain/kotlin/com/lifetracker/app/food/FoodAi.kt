package com.lifetracker.app.food

import com.lifetracker.app.data.AiHealth
import com.lifetracker.app.data.AiProvider
import com.lifetracker.app.data.AiStyle
import com.lifetracker.app.data.AiWire
import com.lifetracker.app.data.FoodAiText
import com.lifetracker.app.data.FoodGrounding
import com.lifetracker.app.data.FoodLibraryData
import com.lifetracker.app.data.KeyCheck
import com.lifetracker.app.data.MealEntity
import com.lifetracker.app.data.PhotoAiException
import com.lifetracker.app.data.PhotoFood
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** What came back, and who said it. */
class AiReading(val food: PhotoFood, val provider: AiProvider, val model: String)

class AiAnswer(val text: String, val provider: AiProvider, val model: String)

/**
 * Reads a described or photographed meal with your own key. The words asked, the reading of the answer and the food-database match
 * are the phone's own files: the AI says what and how much, the calories come from the database wherever the food is in it.
 */
class FoodAi(
    val store: AiKeyStore,
    private val send: (Request) -> Pair<Int, String> = ::sendRequest,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** Keeps [setup]. A changed key or model gets a fresh go, so earlier rests are forgotten. */
    fun save(setup: AiSetup) {
        store.save(setup)
        AiHealth.clear()
    }

    private class Attempt(val provider: AiProvider, val base: String, val key: String, val model: String)

    /**
     * [words] is what you typed (the meal, or a note about the photo), [jpeg] a photo or null. [label] reads a nutrition table.
     * A used-up or refused key moves on to the next key, model or provider, as on the phone.
     */
    suspend fun read(
        words: String,
        jpeg: ByteArray?,
        label: Boolean,
        strong: Boolean,
        library: FoodLibraryData,
        recent: List<MealEntity> = emptyList(),
    ): AiReading = withContext(Dispatchers.IO) {
        if (words.isBlank() && jpeg == null) throw PhotoAiException("Say what you ate, or choose a photo.")
        val setup = store.load()
        val attempts = attempts(setup, photo = jpeg != null, strong = strong)

        val labelled = label && jpeg != null
        val database = FoodGrounding.promptBlock(words, library, FoodGrounding.habitList(recent, library, FoodGrounding.mealAt(LocalTime.now().hour)))
        val prompt = when {
            labelled -> FoodAiText.labelPrompt(words)
            jpeg != null -> FoodAiText.prompt(words, database = database)
            else -> FoodAiText.textPrompt(words, "", database = database)
        }

        tryEach(attempts, strong, setup) { a ->
            val answer = answer(a, jpeg, prompt)
            val food = if (labelled) FoodAiText.parseLabel(answer) else FoodGrounding.ground(FoodAiText.parse(answer), library)
            AiReading(food, a.provider, a.model)
        }
    }

    /** A question in words, answered in words (or, with [json], as JSON), with the same keys and the same falling back. */
    suspend fun ask(prompt: String, strong: Boolean = false, json: Boolean = false): AiAnswer = withContext(Dispatchers.IO) {
        val setup = store.load()
        tryEach(attempts(setup, photo = false, strong = strong), strong, setup) { a ->
            AiAnswer(answer(a, null, prompt, plain = !json).trim(), a.provider, a.model)
        }
    }

    /** Who a question would go to now: the first provider with a key, or null. */
    fun firstProvider(): AiProvider? {
        val setup = store.load()
        return (listOf(setup.provider) + AiProvider.entries).firstOrNull { setup.keysOf(it).isNotEmpty() && setup.base(it).isNotBlank() }
    }

    /** Every key and model worth a try, the chosen provider first. */
    private fun attempts(setup: AiSetup, photo: Boolean, strong: Boolean): List<Attempt> {
        val providers = (listOf(setup.provider) + AiProvider.entries.filter { it != setup.provider })
            .filter { setup.keysOf(it).isNotEmpty() && setup.base(it).isNotBlank() }
        if (providers.isEmpty()) throw PhotoAiException("Add your ${setup.provider.label} key first.")
        val able = providers.filter { !photo || it.photos }
        if (able.isEmpty()) throw PhotoAiException("${setup.provider.label} cannot read photos. Choose a provider that can, or add its key.")
        val attempts = able.flatMap { p ->
            setup.models(p, strong).flatMap { model -> setup.keysOf(p).map { key -> Attempt(p, setup.base(p), key, model) } }
        }.filter { !AiHealth.resting(it.provider, it.key, it.model, now()) }
        if (attempts.isEmpty()) {
            val back = able.flatMap { p ->
                setup.models(p, strong).flatMap { model -> setup.keysOf(p).map { key -> AiHealth.backAt(p, key, model, now()) } }
            }.filter { it > 0 }
            val whenBack = back.minOrNull()?.let { " The first is back " + AiHealth.inText(it - now()) + "." }.orEmpty()
            throw PhotoAiException("Every key is resting (used up, or refused).$whenBack", busy = true)
        }
        return attempts
    }

    private fun <T> tryEach(attempts: List<Attempt>, strong: Boolean, setup: AiSetup, one: (Attempt) -> T): T {
        var last: PhotoAiException? = null
        for (a in attempts) {
            // A rest set by an earlier try in this very loop counts too.
            if (AiHealth.resting(a.provider, a.key, a.model, now())) continue
            try {
                return one(a)
            } catch (e: PhotoAiException) {
                if (e.keyProblem) AiHealth.restKey(a.provider, a.key, now())
                else if (e.busy) AiHealth.restModel(a.provider, a.key, a.model, now() + (if (e.coolMs > 0) e.coolMs else 90_000L))
                if (!e.keyProblem && !FoodAiText.shouldTryOther(e, strong)) throw e
                last = e
            }
        }
        throw last ?: PhotoAiException("${setup.provider.label} did not answer. Try again in a minute.")
    }

    /** Asks each model one tiny question with your first key of [provider], so a wrong key or model name shows up now. */
    suspend fun test(provider: AiProvider): KeyCheck = withContext(Dispatchers.IO) {
        val setup = store.load()
        val key = setup.keysOf(provider).firstOrNull() ?: return@withContext KeyCheck(false, "Add a key first.")
        if (setup.base(provider).isBlank()) return@withContext KeyCheck(false, "Type the web address first.")
        var allOk = true
        val lines = setup.models(provider, strongFirst = false).map { model ->
            try {
                val (code, body) = post(Attempt(provider, setup.base(provider), key, model), null, "Reply with the word OK.")
                when {
                    code in 200..299 -> "$model: works."
                    code == 429 || code == 529 -> "$model: the key works, but this model is busy or its allowance is used up."
                    else -> {
                        allOk = false
                        "$model: " + FoodAiText.failure(provider, code, body, model).message
                    }
                }
            } catch (e: PhotoAiException) {
                allOk = false
                "$model: ${e.message}"
            }
        }
        if (lines.isEmpty()) KeyCheck(false, "Type a model name first.") else KeyCheck(allOk, lines.joinToString("\n"))
    }

    private fun post(a: Attempt, jpeg: ByteArray?, prompt: String, plain: Boolean = false): Pair<Int, String> {
        val request = try {
            if (a.provider.style == AiStyle.GEMINI) {
                val payload = if (jpeg != null) FoodAiText.requestBody(jpeg, prompt, a.model) else FoodAiText.requestBodyText(prompt, a.model)
                // A meal is answered as JSON; a question is answered in ordinary words.
                if (plain) payload.getJSONObject("generationConfig").remove("responseMimeType")
                Request.Builder()
                    .url("${a.base}/models/${a.model}:generateContent")
                    .addHeader("x-goog-api-key", a.key)
                    .post(payload.toString().toRequestBody(JSON))
                    .build()
            } else {
                AiWire.request(a.provider, a.base, a.key, a.model, jpeg, prompt)
            }
        } catch (e: IllegalArgumentException) {
            // The reason is left out on purpose: it can quote the key.
            throw PhotoAiException("The web address or the key has a character that cannot be sent.")
        }
        return try {
            send(request)
        } catch (e: SocketTimeoutException) {
            throw PhotoAiException("${a.provider.company} took too long to answer. Try again.", offline = true, slow = true)
        } catch (e: IOException) {
            throw PhotoAiException("Could not reach ${a.provider.company}. Check the internet and try again.", offline = true)
        }
    }

    /** The model's text, or an error that says whether another key or model is worth a try. */
    private fun answer(a: Attempt, jpeg: ByteArray?, prompt: String, plain: Boolean = false): String {
        val (code, body) = post(a, jpeg, prompt, plain)
        if (code in 200..299) return FoodAiText.answerText(a.provider, body)
        val failed = FoodAiText.failure(a.provider, code, body, a.model)
        val message = failed.message.orEmpty()
        throw when {
            code == 429 || code == 529 -> PhotoAiException(message, busy = true, coolMs = AiHealth.coolFor(body))
            code >= 500 -> PhotoAiException(message, server = true)
            (code == 401 || code == 402 || code == 403 || "did not accept the key" in message) && !failed.keyProblem ->
                PhotoAiException(message, keyProblem = true)
            else -> failed
        }
    }

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
    }
}

private val http by lazy {
    OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS).writeTimeout(60, TimeUnit.SECONDS).build()
}

private fun sendRequest(request: Request): Pair<Int, String> =
    http.newCall(request).execute().use { it.code to it.body?.string().orEmpty() }
