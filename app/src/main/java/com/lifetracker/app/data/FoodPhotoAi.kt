package com.lifetracker.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.core.content.edit
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * The keys and models for "fill from a photo" and the assistant. Kept in a file that is left out of backups, so the keys stay on this phone.
 * Each provider keeps its own keys (a pool: when one is used up the next is tried) and its own model names, so switching back and forth loses nothing.
 */
object FoodAiSettings {
    const val FILE = "food_ai"
    const val DEFAULT_MODEL = "gemini-3.5-flash-lite"
    const val DEFAULT_STRONG_MODEL = "gemini-3.8-flash"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Gemini keeps the names it always had, so a key saved by an older version still works. */
    private fun slot(provider: AiProvider, name: String): String = if (provider == AiProvider.GEMINI) name else provider.key + "_" + name

    fun provider(context: Context): AiProvider = AiProvider.of(prefs(context).getString("provider", null))

    fun defaultModel(provider: AiProvider): String = provider.quick
    fun defaultStrong(provider: AiProvider): String = provider.strong

    /** The first key of the pool (what older code and the one-key screens mean by "the key"). */
    fun key(context: Context, provider: AiProvider = provider(context)): String =
        prefs(context).getString(slot(provider, "key"), "")?.trim().orEmpty()

    /** Every key of [provider], in the order they are tried. A phone that only ever had one key has a pool of that one. */
    fun pool(context: Context, provider: AiProvider = provider(context)): List<AiKey> {
        val text = prefs(context).getString(slot(provider, "pool"), null)
        val parsed = if (text.isNullOrBlank()) null else decodePool(text)
        if (parsed != null) return parsed
        val single = key(context, provider)
        return if (single.isEmpty()) emptyList() else listOf(AiKey(single, "Key 1"))
    }

    /** The keys of [provider] that may be used for [job] (FOOD or ASSISTANT). */
    fun keys(context: Context, provider: AiProvider, job: KeyUse): List<AiKey> = pool(context, provider).filter { it.key.isNotBlank() && it.use.allows(job) }

    /** Whether [provider] (the chosen one by default) has a key for [job]. */
    fun ready(context: Context, job: KeyUse, provider: AiProvider = provider(context)): Boolean = keys(context, provider, job).isNotEmpty()

    /** Whether any provider has a key for [job]: the others are tried when the chosen one is used up. */
    fun anyReady(context: Context, job: KeyUse): Boolean = AiProvider.entries.any { ready(context, job, it) }

    fun savePool(context: Context, provider: AiProvider, list: List<AiKey>) {
        val clean = cleanPool(list)
        prefs(context).edit {
            putString(slot(provider, "pool"), encodePool(clean))
            putString(slot(provider, "key"), clean.firstOrNull()?.key.orEmpty())
        }
        AiHealth.clear()
    }

    /** The address requests go to: the one typed in for "Other", the provider's own otherwise. */
    fun baseUrl(context: Context, provider: AiProvider): String =
        if (provider.custom) prefs(context).getString("custom_base", "")?.trim().orEmpty() else provider.base

    fun setCustomBase(context: Context, base: String) = prefs(context).edit { putString("custom_base", AiWire.cleanBase(base)) }

    fun model(context: Context, provider: AiProvider = provider(context)): String =
        prefs(context).getString(slot(provider, "model"), null)?.trim().orEmpty().ifEmpty { defaultModel(provider) }

    fun strongModel(context: Context, provider: AiProvider = provider(context)): String =
        prefs(context).getString(slot(provider, "strong"), null)?.trim().orEmpty().ifEmpty { defaultStrong(provider) }

    /** A model field can hold several names, separated by commas or line breaks: they are tried in order. */
    fun modelList(text: String): List<String> = FoodAiText.modelList(text)

    /** [text] with [id] added at the end, unless it is already there. */
    fun addModel(text: String, id: String): String {
        val list = modelList(text)
        return if (list.any { it.equals(id.trim(), ignoreCase = true) } || id.isBlank()) list.joinToString(", ") else (list + id.trim()).joinToString(", ")
    }

    /** The one-time "your photo goes to ..." notice is shown once for each provider. */
    fun noticeSeen(context: Context, provider: AiProvider = provider(context)): Boolean = prefs(context).getBoolean(slot(provider, "notice"), false)

    /** Saves one key (replacing the first of the pool) with the model names. */
    fun save(context: Context, provider: AiProvider, key: String, model: String, strong: String) {
        val rest = pool(context, provider).drop(1)
        val first = pool(context, provider).firstOrNull()
        savePool(context, provider, (if (key.isBlank()) emptyList() else listOf(AiKey(key, first?.label.orEmpty(), first?.use ?: KeyUse.BOTH))) + rest)
        saveModels(context, provider, model, strong)
    }

    fun saveModels(context: Context, provider: AiProvider, model: String, strong: String) {
        prefs(context).edit {
            putString(slot(provider, "model"), model.trim())
            putString(slot(provider, "strong"), strong.trim())
        }
    }

    fun setProvider(context: Context, provider: AiProvider) = prefs(context).edit { putString("provider", provider.key) }

    fun markNoticeSeen(context: Context, provider: AiProvider = provider(context)) = prefs(context).edit { putBoolean(slot(provider, "notice"), true) }

    /** One line for the Settings list: who reads the photos, and with which model. */
    fun summary(context: Context): String {
        val provider = provider(context)
        val n = pool(context, provider).size
        return if (n == 0) "Not set up yet · " + provider.label
        else provider.label + " · " + model(context, provider) + (if (n > 1) " · $n keys" else "")
    }

    /** No blank or repeated keys, in order, with a name for each. */
    fun cleanPool(list: List<AiKey>): List<AiKey> =
        list.map { it.copy(key = it.key.trim(), label = it.label.trim()) }.filter { it.key.isNotEmpty() }.distinctBy { it.key }
            .mapIndexed { i, k -> if (k.label.isEmpty()) k.copy(label = "Key " + (i + 1)) else k }

    fun encodePool(list: List<AiKey>): String =
        JSONArray().also { arr -> list.forEach { arr.put(JSONObject().put("k", it.key).put("l", it.label).put("u", it.use.id)) } }.toString()

    fun decodePool(text: String): List<AiKey>? {
        val arr = runCatching { JSONArray(text) }.getOrNull() ?: return null
        return cleanPool((0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            AiKey(o.optString("k"), o.optString("l"), KeyUse.of(o.optString("u")))
        })
    }
}

/**
 * Asks Google's Gemini what is in a food photo. The method is the one the open-source calorie apps (Fud AI, CalorieMate) use:
 * a small JPEG goes inline with a prompt that asks for JSON only, with thinking turned down so the answer is quick,
 * and the result is shown to you to check before anything is saved.
 */

object FoodPhotoAi {
    private const val BASE = "https://generativelanguage.googleapis.com/v1beta"
    private const val MAX_SIDE = 1600
    private const val JPEG_QUALITY = 80
    private val JSON = "application/json; charset=utf-8".toMediaType()
    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    // The words of the requests and the reading of the answers live in [FoodAiText], which the PC app shares.
    fun prompt(note: String, fields: List<FieldDef> = FoodFields.FIXED, corrections: List<Pair<String, String>> = emptyList(), database: String = ""): String =
        FoodAiText.prompt(note, fields, corrections, database)

    fun textPrompt(text: String, note: String, fields: List<FieldDef> = FoodFields.FIXED, corrections: List<Pair<String, String>> = emptyList(), database: String = ""): String =
        FoodAiText.textPrompt(text, note, fields, corrections, database)

    fun labelPrompt(note: String, fields: List<FieldDef> = FoodFields.FIXED): String = FoodAiText.labelPrompt(note, fields)

    fun thinkingLevel(model: String): String? = FoodAiText.thinkingLevel(model)

    fun requestBody(jpeg: ByteArray, prompt: String, model: String): JSONObject = FoodAiText.requestBody(jpeg, prompt, model)

    fun requestBodyText(prompt: String, model: String): JSONObject = FoodAiText.requestBodyText(prompt, model)

    fun extractJson(text: String): String? = FoodAiText.extractJson(text)

    fun parse(text: String, fields: List<FieldDef> = FoodFields.FIXED): PhotoFood = FoodAiText.parse(text, fields)

    fun parseLabel(text: String, fields: List<FieldDef> = FoodFields.FIXED): PhotoFood = FoodAiText.parseLabel(text, fields)

    fun answerText(body: String): String = FoodAiText.answerText(body)

    fun answerText(provider: AiProvider, body: String): String = FoodAiText.answerText(provider, body)

    fun failure(code: Int, body: String, model: String): PhotoAiException = FoodAiText.failure(code, body, model)

    fun failure(provider: AiProvider, code: Int, body: String, model: String): PhotoAiException = FoodAiText.failure(provider, code, body, model)

    fun shouldTryOther(e: PhotoAiException, strong: Boolean): Boolean = FoodAiText.shouldTryOther(e, strong)

    fun modelOrder(chosen: String, other: String): List<String> = FoodAiText.modelOrder(chosen, other)

    /** A small, upright JPEG from a photo the camera or the gallery gave. */
    suspend fun prepare(context: Context, uri: Uri): ByteArray = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        // With inJustDecodeBounds the decoder returns no bitmap, only the size in [bounds], so a null result is normal here.
        val opened = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds); true } ?: false
        if (!opened) throw PhotoAiException("Could not open the photo.")
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw PhotoAiException("That file is not a photo Kairos can read.")
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        var bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: throw PhotoAiException("Could not read the photo.")
        val turn = runCatching {
            resolver.openInputStream(uri)?.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            }
        }.getOrNull() ?: 0f
        val scale = MAX_SIDE.toFloat() / maxOf(bitmap.width, bitmap.height)
        if (turn != 0f || scale < 1f) {
            val matrix = Matrix().apply {
                if (scale < 1f) postScale(scale, scale)
                if (turn != 0f) postRotate(turn)
            }
            bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }
        ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            out.toByteArray()
        }
    }

    /** The database foods this person logs most, for the prompt; empty when there is no history or it cannot be read. */
    private suspend fun habitFoods(context: Context, lib: FoodLibraryData): List<LibraryFood> =
        try {
            val meals = AppDatabase.get(context).foodDao().recentMealsNow()
            FoodGrounding.habitList(meals, lib, FoodGrounding.mealAt(java.time.LocalTime.now().hour))
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }

    /** Sends the photo and returns what the model saw. [strong] uses the bigger model. */
    suspend fun analyze(context: Context, jpeg: ByteArray, note: String, strong: Boolean): PhotoFood =
        withContext(Dispatchers.IO) {
            val lib = FoodLibrary.get(context)
            val database = FoodGrounding.promptBlock(note, lib, habitFoods(context, lib))
            send(context, jpeg, strong, { fields, fixes -> prompt(note, fields, fixes, database) }, { text, fields -> FoodGrounding.ground(parse(text, fields), lib) })
        }

    /** Sends a photo of a nutrition table and returns one serving of the product. */
    suspend fun analyzeLabel(context: Context, jpeg: ByteArray, note: String, strong: Boolean): PhotoFood =
        withContext(Dispatchers.IO) { send(context, jpeg, strong, { fields, _ -> labelPrompt(note, fields) }, { text, fields -> parseLabel(text, fields) }) }

    /** Sends a typed or spoken meal and returns what the model made of it. */
    suspend fun analyzeText(context: Context, text: String, note: String, strong: Boolean): PhotoFood =
        withContext(Dispatchers.IO) {
            val lib = FoodLibrary.get(context)
            val database = FoodGrounding.promptBlock("$text $note", lib, habitFoods(context, lib))
            send(context, null, strong, { fields, fixes -> textPrompt(text, note, fields, fixes, database) }, { answer, fields -> FoodGrounding.ground(parse(answer, fields), lib) })
        }

    /**
     * Sends [prompt] (and a photo, if there is one) with the same key, provider and models as the food reader and returns the
     * model's answer as text (JSON, since the request asks for it). The assistant chat uses this. [strong] uses the bigger model.
     */
    suspend fun ask(context: Context, prompt: String, jpeg: ByteArray?, strong: Boolean): String =
        withContext(Dispatchers.IO) { send(context, jpeg, strong, { _, _ -> prompt }, { text, _ -> text }, withFoodNotes = false, job = KeyUse.ASSISTANT) }

    /** One key of one provider with one model: a single try in the order the pool and the model list give. */
    internal class Attempt(val provider: AiProvider, val base: String, val key: String, val model: String)

    /**
     * Every try, in order: the chosen provider's models one after the other, each with all of its keys, then the other providers that have a
     * key for this job (and can read a photo, when there is one). A key and model that are resting are left out.
     */
    internal fun plan(context: Context, job: KeyUse, strong: Boolean, withPhoto: Boolean, nowMs: Long = System.currentTimeMillis()): List<Attempt> {
        val chosen = FoodAiSettings.provider(context)
        val providers = listOf(chosen) + AiProvider.entries.filter { it != chosen }
        val all = ArrayList<Attempt>()
        for (provider in providers) {
            val keys = FoodAiSettings.keys(context, provider, job)
            if (keys.isEmpty() || (withPhoto && !provider.photos)) continue
            val base = FoodAiSettings.baseUrl(context, provider)
            if (base.isBlank()) continue
            val first = FoodAiSettings.modelList(if (strong) FoodAiSettings.strongModel(context, provider) else FoodAiSettings.model(context, provider))
            val second = FoodAiSettings.modelList(if (strong) FoodAiSettings.model(context, provider) else FoodAiSettings.strongModel(context, provider))
            for (model in (first + second).distinctBy { it.lowercase() }) for (k in keys) all += Attempt(provider, base, k.key, model)
        }
        return all.filter { !AiHealth.resting(it.provider, it.key, it.model, nowMs) }
    }

    private suspend fun <T> send(
        context: Context,
        jpeg: ByteArray?,
        strong: Boolean,
        promptFor: (List<FieldDef>, List<Pair<String, String>>) -> String,
        parser: (String, List<FieldDef>) -> T,
        withFoodNotes: Boolean = true,
        job: KeyUse = KeyUse.FOOD,
    ): T {
        val provider = FoodAiSettings.provider(context)
        if (!FoodAiSettings.ready(context, job, provider) && AiProvider.entries.none { FoodAiSettings.ready(context, job, it) }) {
            throw PhotoAiException("Add your ${provider.label} key first.")
        }
        val attempts = plan(context, job, strong, jpeg != null)
        if (attempts.isEmpty()) {
            val now = System.currentTimeMillis()
            val back = AiProvider.entries.flatMap { p ->
                FoodAiSettings.keys(context, p, job).flatMap { k -> (FoodAiSettings.modelList(FoodAiSettings.model(context, p)) + FoodAiSettings.modelList(FoodAiSettings.strongModel(context, p))).map { m -> AiHealth.backAt(p, k.key, m, now) } }
            }.filter { it > 0 }
            throw when {
                back.isNotEmpty() -> PhotoAiException("Every key is resting (used up, or refused). The first is back " + AiHealth.inText(back.min() - now) + ".", busy = true)
                jpeg != null && !provider.photos -> PhotoAiException("${provider.label} cannot read photos. Choose a provider that can in the AI settings, or add its key.")
                provider.custom && FoodAiSettings.baseUrl(context, provider).isBlank() -> PhotoAiException("Type the web address of your provider in the AI settings.")
                else -> PhotoAiException("Add your ${provider.label} key first.")
            }
        }
        val fields = FoodFields.defs(context)
        val prompt = if (withFoodNotes) promptFor(fields, FoodAiMemory.load(context)) + MyPortions.promptLine(context) else promptFor(fields, emptyList())
        for ((index, a) in attempts.withIndex()) {
            if (a.model.isBlank()) {
                if (index == attempts.lastIndex) throw PhotoAiException("Add a model name for ${a.provider.label} in the AI settings.")
                continue
            }
            try {
                return callOne(a.provider, a.key, a.model, jpeg, prompt, fields, parser, fallbackReady = index < attempts.lastIndex, base = a.base)
            } catch (e: PhotoAiException) {
                val now = System.currentTimeMillis()
                if (e.keyProblem) AiHealth.restKey(a.provider, a.key, now)
                else if (e.busy) AiHealth.restModel(a.provider, a.key, a.model, now + (if (e.coolMs > 0) e.coolMs else 90_000L))
                // A used-up or refused key, a busy or failing provider, or a big model that is too slow: the next key, model or provider gets a go.
                val goOn = e.keyProblem || shouldTryOther(e, strong)
                if (!goOn || index == attempts.lastIndex) throw e
            }
        }
        throw PhotoAiException("${provider.label} did not answer. Try again in a minute.")
    }

    /** One model, one request, with a short wait and a retry when it is busy. With [fallbackReady] a used-up allowance is reported at once as busy. */
    private suspend fun <T> callOne(
        provider: AiProvider,
        key: String,
        model: String,
        jpeg: ByteArray?,
        prompt: String,
        fields: List<FieldDef>,
        parser: (String, List<FieldDef>) -> T,
        fallbackReady: Boolean,
        base: String = "",
    ): T {
        val request = when (provider.style) {
            AiStyle.GEMINI -> {
                val payload = if (jpeg != null) requestBody(jpeg, prompt, model) else requestBodyText(prompt, model)
                Request.Builder()
                    .url("$BASE/models/$model:generateContent")
                    .addHeader("x-goog-api-key", key)
                    .post(payload.toString().toRequestBody(JSON))
                    .build()
            }
            else -> AiWire.request(provider, base.ifBlank { provider.base }, key, model, jpeg, prompt)
        }
        val delays = longArrayOf(2_000, 5_000)
        var attempt = 0
        var netRetry = 0
        while (true) {
            val (code, body) = try {
                client.newCall(request).execute().use { it.code to it.body?.string().orEmpty() }
            } catch (e: IOException) {
                AppLog.e("FoodAi", "Request to ${provider.company} failed: " + e.javaClass.simpleName + " " + e.message)
                if (e is java.net.SocketTimeoutException) {
                    throw PhotoAiException("${provider.company} took too long to answer. The bigger model can be slow with a long chat: try again, or send a shorter message.", offline = true, slow = true)
                }
                // A dropped connection often works a moment later, so try once more before giving up.
                if (netRetry < 1) {
                    netRetry++
                    delay(2_000)
                    continue
                }
                throw PhotoAiException("Could not reach ${provider.company} (${e.javaClass.simpleName}). Check the internet and try again.", offline = true)
            }
            when {
                code in 200..299 -> return parser(answerText(provider, body), fields)
                (code == 429 || code == 529) && fallbackReady ->
                    throw PhotoAiException(failure(provider, code, body, model).message.orEmpty(), busy = true, coolMs = AiHealth.coolFor(body))
                (code == 429 || code == 503 || code == 500 || code == 529) && attempt < delays.size -> {
                    delay(delays[attempt]); attempt++
                }
                else -> {
                    val f = failure(provider, code, body, model)
                    throw when {
                        code >= 500 -> PhotoAiException(f.message.orEmpty(), server = true)
                        (code in 401..403 || f.message.orEmpty().contains("did not accept the key")) && !f.keyProblem -> PhotoAiException(f.message.orEmpty(), keyProblem = true)
                        else -> f
                    }
                }
            }
        }
    }

    /** What is being read, for [compare]. */
    enum class Read { MEAL, LABEL, TEXT }

    /**
     * Asks every model on the compare list the same question at once and returns each one's answer, or why it failed, in the order
     * they were chosen. One model failing never spoils the others.
     */
    suspend fun compare(context: Context, jpeg: ByteArray?, read: Read, note: String, text: String = ""): List<CompareResult> = withContext(Dispatchers.IO) {
        val entries = CompareSettings.models(context)
        val fields = FoodFields.defs(context)
        val corrections = FoodAiMemory.load(context)
        val lib = FoodLibrary.get(context)
        val habit = habitFoods(context, lib)
        val prompt = when (read) {
            Read.MEAL -> prompt(note, fields, corrections, FoodGrounding.promptBlock(note, lib, habit))
            Read.LABEL -> labelPrompt(note, fields)
            Read.TEXT -> textPrompt(text, note, fields, corrections, FoodGrounding.promptBlock("$text $note", lib, habit))
        } + MyPortions.promptLine(context)
        val parser: (String, List<FieldDef>) -> PhotoFood = if (read == Read.LABEL) { t, f -> parseLabel(t, f) } else { t, f -> FoodGrounding.ground(parse(t, f), lib) }
        coroutineScope {
            entries.map { entry ->
                async {
                    val started = System.currentTimeMillis()
                    fun took() = System.currentTimeMillis() - started
                    try {
                        val key = FoodAiSettings.keys(context, entry.provider, KeyUse.FOOD).firstOrNull()?.key.orEmpty()
                        if (key.isEmpty()) throw PhotoAiException("Add your ${entry.provider.label} key in Settings → AI first.")
                        val food = callOne(entry.provider, key, entry.model, jpeg, prompt, fields, parser, fallbackReady = false, base = FoodAiSettings.baseUrl(context, entry.provider))
                        CompareResult(entry, food, null, took())
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: PhotoAiException) {
                        CompareResult(entry, null, e.message.orEmpty(), took(), e.offline)
                    } catch (e: Exception) {
                        CompareResult(entry, null, "Something went wrong: " + (e.message ?: e.javaClass.simpleName), took())
                    }
                }
            }.awaitAll()
        }
    }

    /**
     * Reads each case of [cases] (from its name only) with each model of [models], one model after the other within a model so a free
     * allowance of a few requests a minute is not hit all at once, and the models side by side. [onStep] is told after every answer.
     */
    suspend fun testModels(
        context: Context,
        models: List<CompareModel>,
        cases: List<ModelTest.Case>,
        onStep: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): List<ModelTest.Score> = withContext(Dispatchers.IO) {
        val fields = FoodFields.defs(context)
        val lib = FoodLibrary.get(context)
        val habit = habitFoods(context, lib)
        val total = models.size * cases.size
        val done = java.util.concurrent.atomic.AtomicInteger(0)
        coroutineScope {
            models.map { entry ->
                async {
                    val answers = ArrayList<Pair<Double, Double>?>()
                    val millis = ArrayList<Long>()
                    var problem = ""
                    val key = FoodAiSettings.keys(context, entry.provider, KeyUse.FOOD).firstOrNull()?.key.orEmpty()
                    for (case in cases) {
                        if (key.isEmpty()) {
                            problem = "Add your ${entry.provider.label} key in Settings → AI and press Save first."
                            answers += null
                        } else {
                            val prompt = textPrompt(case.text, "", fields, emptyList(), FoodGrounding.promptBlock(case.text, lib, habit)) + MyPortions.promptLine(context)
                            val started = System.currentTimeMillis()
                            var food: PhotoFood? = null
                            for (attempt in 0..1) {
                                try {
                                    food = callOne(
                                        entry.provider, key, entry.model, null, prompt, fields,
                                        { t, f -> FoodGrounding.ground(parse(t, f), lib) }, fallbackReady = false, base = FoodAiSettings.baseUrl(context, entry.provider),
                                    )
                                    break
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: PhotoAiException) {
                                    if (problem.isEmpty()) problem = e.message.orEmpty()
                                    if (!e.busy || attempt == 1) break
                                    delay(20_000)
                                } catch (e: Exception) {
                                    if (problem.isEmpty()) problem = "Something went wrong: " + (e.message ?: e.javaClass.simpleName)
                                    break
                                }
                            }
                            answers += food?.let { it.kcal to it.protein }
                            if (food != null) millis += System.currentTimeMillis() - started
                            delay(1_200)
                        }
                        onStep(done.incrementAndGet(), total)
                    }
                    ModelTest.score(entry, cases, answers, millis, problem)
                }
            }.awaitAll()
        }
    }

    /** Asks each model one tiny question with the key as typed (before saving it), so a wrong key or model name shows up now and not at the first photo. */
    suspend fun checkKey(provider: AiProvider, key: String, models: List<Pair<String, String>>, base: String = provider.base): KeyCheck = when {
        provider.style == AiStyle.GEMINI -> checkGeminiKey(key, models)
        provider == AiProvider.OPENROUTER -> OpenRouterAi.checkKey(key, models)
        else -> checkWireKey(provider, key, models, base)
    }

    private suspend fun checkWireKey(provider: AiProvider, key: String, models: List<Pair<String, String>>, base: String): KeyCheck = withContext(Dispatchers.IO) {
        if (key.isBlank()) return@withContext KeyCheck(false, "Paste the key first.")
        if (base.isBlank()) return@withContext KeyCheck(false, "Type the web address first.")
        var allOk = true
        val lines = models.filter { it.second.isNotBlank() }.map { (label, model) ->
            val (code, text) = try {
                client.newCall(AiWire.checkRequest(provider, base, key.trim(), model.trim())).execute().use { it.code to it.body?.string().orEmpty() }
            } catch (e: IOException) {
                return@withContext KeyCheck(false, "Could not reach ${provider.company}. Check the internet and test again.")
            } catch (e: IllegalArgumentException) {
                return@withContext KeyCheck(false, "That web address does not look right.")
            }
            when {
                code in 200..299 -> "$label model ($model): works."
                code == 429 || code == 529 -> "$label model ($model): the key works, but this model is busy or its allowance is used up."
                else -> { allOk = false; "$label model ($model): " + AiWire.failure(provider, code, text, model).message }
            }
        }
        if (lines.isEmpty()) KeyCheck(false, "Type a model name first.") else KeyCheck(allOk, lines.joinToString("\n"))
    }

    private suspend fun checkGeminiKey(key: String, models: List<Pair<String, String>>): KeyCheck = withContext(Dispatchers.IO) {
        if (key.isBlank()) return@withContext KeyCheck(false, "Paste the key first.")
        var allOk = true
        val lines = models.map { (label, model) ->
            val config = JSONObject().put("maxOutputTokens", 64)
            thinkingLevel(model)?.let { config.put("thinkingConfig", JSONObject().put("thinkingLevel", it)) }
            val body = JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", "Reply with the word OK.")))))
                .put("generationConfig", config)
            val request = Request.Builder()
                .url("$BASE/models/${model.trim()}:generateContent")
                .addHeader("x-goog-api-key", key.trim())
                .post(body.toString().toRequestBody(JSON))
                .build()
            val result = try {
                client.newCall(request).execute().use { it.code to it.body?.string().orEmpty() }
            } catch (e: IOException) {
                return@withContext KeyCheck(false, "Could not reach Google. Check the internet and test again.")
            }
            val (code, text) = result
            when {
                code in 200..299 -> "$label model ($model): works."
                code == 429 -> "$label model ($model): the key works, but today's free allowance is used up."
                else -> { allOk = false; "$label model ($model): " + failure(code, text, model).message }
            }
        }
        KeyCheck(allOk, lines.joinToString("\n"))
    }
}
