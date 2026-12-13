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
import java.util.Base64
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

/** What a key may be used for. */
enum class KeyUse(val id: String, val label: String) {
    BOTH("both", "Everything"), FOOD("food", "Food only"), ASSISTANT("assistant", "Assistant only");

    /** Whether a key set to this may be used for [job] (FOOD or ASSISTANT). */
    fun allows(job: KeyUse): Boolean = this == BOTH || this == job

    companion object {
        fun of(id: String?): KeyUse = entries.firstOrNull { it.id == id } ?: BOTH
    }
}

/** One key of the pool of a provider, with a name to tell it apart and what it may be used for. */
data class AiKey(val key: String, val label: String = "", val use: KeyUse = KeyUse.BOTH)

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
    fun modelList(text: String): List<String> = text.split(',', '\n', ';').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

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

/** One food on the plate, as the photo reader saw it. */
data class PhotoItem(
    val name: String,
    val grams: Double,
    val kcal: Double,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    /** The id of the database food the AI picked for it from the shortlist ("" for none); after [FoodGrounding] the id that was used. */
    val dbId: String = "",
    /** True when these numbers were taken from the food database, not guessed by the AI. */
    val fromDb: Boolean = false,
) {
    fun label(): String = if (grams > 0) name + " " + Math.round(grams) + " g" else name
}

/** What the model said about one photo. Every number is for the whole serving shown ([servingGrams]), not per 100 g. */
data class PhotoFood(
    val name: String,
    val servingGrams: Double,
    val kcal: Double,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    val fiber: Double,
    val sugar: Double,
    val sodiumMg: Double,
    val sat: Double,
    val mono: Double,
    val poly: Double,
    val drink: Boolean,
    val ingredients: List<String>,
    /** True when the model gave no weight, so 100 g was assumed. */
    val weightGuessed: Boolean,
    /** Vitamins, minerals and your own nutrients for the whole serving, by nutrient id. Only the ones you asked for in your boxes. */
    val micro: Map<String, Double> = emptyMap(),
    /** The foods the photo reader saw on the plate, each with its own weight and main numbers (for the whole amount seen). */
    val items: List<PhotoItem> = emptyList(),
    /** Grams of cooking oil, ghee, butter, cream or dressing the reader thinks went into it. Already counted in the calories and fat. */
    val cookingFatG: Double = 0.0,
    /** The share (0 to 1) of the calories that came from the food database instead of the AI's own numbers. */
    val dbShare: Double = 0.0,
) {
    /** True when (nearly) all of the calories come from the food database. */
    val fromDatabase: Boolean get() = dbShare >= FoodGrounding.DATABASE_SHARE

    /** True when the plate holds several foods with calories of their own, so they can be ticked one by one. */
    val canSplit: Boolean get() = items.size >= 2 && items.sumOf { it.kcal } > 0

    /** The numbers per 100 g (or 100 ml), which is how foods are kept. */
    fun per100(): PhotoFood {
        val k = 100.0 / servingGrams
        return copy(
            servingGrams = 100.0, kcal = kcal * k, protein = protein * k, carbs = carbs * k, fat = fat * k,
            fiber = fiber * k, sugar = sugar * k, sodiumMg = sodiumMg * k, sat = sat * k, mono = mono * k, poly = poly * k,
            micro = micro.mapValues { it.value * k },
            items = emptyList(),
        )
    }
}

/** [busy] marks a model whose free allowance is used up, so the next model can be tried at once. */
class PhotoAiException(
    message: String,
    val offline: Boolean = false,
    val busy: Boolean = false,
    /** The model did not answer in time. */
    val slow: Boolean = false,
    /** The provider had a problem of its own (a 5xx) that outlasted the retries. */
    val server: Boolean = false,
    /** The key was refused or has no credit left: the next key is tried, and this one rests for hours. */
    val keyProblem: Boolean = false,
    /** For a busy answer: how many milliseconds this key and model should rest (0 when not known). */
    val coolMs: Long = 0L,
) : IOException(message)

/**
 * Asks Google's Gemini what is in a food photo. The method is the one the open-source calorie apps (Fud AI, CalorieMate) use:
 * a small JPEG goes inline with a prompt that asks for JSON only, with thinking turned down so the answer is quick,
 * and the result is shown to you to check before anything is saved.
 */
private fun JSONObject.positive(key: String): Double = if (isNull(key)) 0.0 else optDouble(key, 0.0).takeIf { it.isFinite() && it > 0 } ?: 0.0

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

    /** The JSON the model is asked to answer with: only the boxes in the form, then (for a plate) the foods on it. */
    private fun shape(fields: List<FieldDef>, withItems: Boolean): String {
        val fixed = fields.filter { it.fixed }.ifEmpty { listOf(FoodFields.FIXED.first()) }
        val nutrients = fields.filter { !it.fixed }
        val shape = StringBuilder("{\"name\":\"...\",\"serving_size_grams\":0")
        for (f in fixed) shape.append(",\"").append(f.aiKey).append("\":").append(if (f.id == FoodFields.KCAL) "0" else "0.0")
        if (nutrients.isNotEmpty()) {
            shape.append(",\"nutrients\":{")
            shape.append(nutrients.joinToString(",") { "\"" + it.aiKey + "\":0.0" })
            shape.append("}")
        }
        shape.append(",\"is_drink\":false")
        if (withItems) shape.append(",\"cooking_fat_grams\":0.0")
        if (withItems) shape.append(",\"items\":[{\"name\":\"...\",\"grams\":0.0,\"calories\":0,\"protein\":0.0,\"carbs\":0.0,\"fat\":0.0,\"db_id\":null}]")
        shape.append("}")
        return shape.toString()
    }

    private fun nutrientUnits(fields: List<FieldDef>): String {
        val nutrients = fields.filter { !it.fixed }
        return if (nutrients.isEmpty()) "" else "In nutrients, give each amount in the unit shown: " +
            nutrients.joinToString("; ") { it.aiKey + " = " + it.label + " in " + it.unit } + ". "
    }

    private const val UNITS = "Calories are an integer. Protein, carbs, fat, fiber, sugar and the fat types are grams; sodium is milligrams. "

    private fun mealPrompt(
        intro: String, fields: List<FieldDef>, hint: String, hintLead: String, seesPhoto: Boolean,
        corrections: List<Pair<String, String>> = emptyList(),
        database: String = "",
    ): String = buildString {
        append(intro + "\nRespond ONLY with JSON in this shape:\n" + shape(fields, withItems = true) + "\n")
        append("All numbers are for the whole serving (serving_size_grams, or millilitres for a drink), not per 100 g. " + UNITS)
        append(nutrientUnits(fields))
        append("Give only the numbers listed in the shape above. ")
        append(
            "cooking_fat_grams is how many grams of cooking oil, ghee, butter, cream or dressing went into the food. It is already counted in the calories and fat, " +
                "and it is 0 when there is none. Restaurant, delivery and street food usually has more oil than home cooking, so do not assume a little. ",
        )
        append(
            if (seesPhoto) "If a nutrition label is visible, use its numbers. Otherwise estimate, including the oil and ghee used in cooking. "
            else "Estimate, including the oil and ghee used in cooking. ",
        )
        append(
            (if (seesPhoto) "Put a visible count in the name, for example \"3 rotis with dal\". " else "Put the counts in the name, for example \"3 rotis with dal\". ") +
                "When there are several foods, name the whole meal and list each food once in items (at most 12), each with its own weight, calories, protein, carbs and fat; the items should add up to the totals. For a single food give one item. " +
                "Use null for a number you cannot estimate.",
        )
        if (hint.isNotBlank()) append("\n\n$hintLead ${hint.trim()}\nUse this to improve the name, the portion size and the numbers.")
        append(
            " Name each item the way a food composition table would (\"Chapati\", \"Dal tadka\", \"Plain rice, cooked\", \"Chicken biryani\"), one food per item, " +
                "and say whether it is cooked or raw; the app looks every item up in its food database and uses the database calories, so the weight in grams of each item matters most.",
        )
        if (database.isNotBlank()) append(database)
        if (corrections.isNotEmpty()) {
            append(
                "\n\nEarlier the user corrected foods that were named wrongly. Take care with similar foods; this is a hint, not a rule: " +
                    corrections.joinToString("; ") { "\"" + it.first + "\" was really \"" + it.second + "\"" } + ".",
            )
        }
    }

    fun prompt(note: String, fields: List<FieldDef> = FoodFields.FIXED, corrections: List<Pair<String, String>> = emptyList(), database: String = ""): String = mealPrompt(
        "Look at this food photo. Identify the food (Indian dishes are common) and estimate what is on the plate or in the glass.",
        fields, note, "The user says about this food:", seesPhoto = true, corrections = corrections, database = database,
    )

    /** For a meal that was typed or spoken instead of photographed. */
    fun textPrompt(text: String, note: String, fields: List<FieldDef> = FoodFields.FIXED, corrections: List<Pair<String, String>> = emptyList(), database: String = ""): String = mealPrompt(
        "The user describes what they ate or drank: \"" + text.trim() + "\". Work out the foods (Indian dishes are common) and estimate the amounts " +
            "from the counts and sizes they gave; use usual home portions where they gave none (a roti about 40 g, a katori of dal about 150 g, a glass about 250 ml).",
        fields, note, "The user adds:", seesPhoto = false, corrections = corrections, database = database,
    )

    /** For a photo of the nutrition table on a pack: read it, do not estimate. */
    fun labelPrompt(note: String, fields: List<FieldDef> = FoodFields.FIXED): String = buildString {
        append("This is a photo of the nutrition facts table on a food package. Read the table; do not guess what is not printed.\nRespond ONLY with JSON in this shape:\n")
        append(shape(fields, withItems = false) + "\n")
        append(
            "name is the product name. The numbers are PER 100 g (or per 100 ml for a drink). If the table has only a per-serving column, convert it " +
                "to per 100 g using the serving size. serving_size_grams is the weight (or millilitres) of ONE serving as printed on the pack, or 0 if none is printed. " + UNITS +
                "If only salt is given, sodium is the salt in grams times 400. ",
        )
        append(nutrientUnits(fields))
        append("Give only the numbers listed in the shape above. Use null for a number that is not on the label.")
        if (note.isNotBlank()) append("\n\nThe user says about this product: ${note.trim()}")
    }

    /** "minimal" for the small models, "low" for newer big ones, nothing for models that do not take the setting. */
    fun thinkingLevel(model: String): String? {
        val id = model.trim().lowercase().substringAfterLast('/')
        val m = Regex("""^gemini-(\d+)(?:\.(\d+))?-(.+)$""").find(id) ?: return null
        val major = m.groupValues[1].toIntOrNull() ?: return null
        val minor = m.groupValues[2].toIntOrNull() ?: 0
        val variant = m.groupValues[3]
        if (major < 3) return null
        return when {
            variant.startsWith("flash-lite") -> "minimal"
            variant.startsWith("flash") && (major > 3 || minor >= 7) -> "low"
            variant.startsWith("flash") -> "minimal"
            else -> "low"
        }
    }

    /** The most a model may write in one answer: food JSON is short, but an assistant answer can be long. */
    const val MAX_ANSWER_TOKENS = 8000

    fun requestBody(jpeg: ByteArray, prompt: String, model: String): JSONObject {
        val config = JSONObject().put("maxOutputTokens", MAX_ANSWER_TOKENS).put("responseMimeType", "application/json")
        thinkingLevel(model)?.let { config.put("thinkingConfig", JSONObject().put("thinkingLevel", it)) }
        val parts = JSONArray()
            .put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/jpeg").put("data", Base64.getEncoder().encodeToString(jpeg))))
            .put(JSONObject().put("text", prompt))
        return JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
            .put("generationConfig", config)
    }

    /** The same request without a photo, for a meal that was typed or spoken. */
    fun requestBodyText(prompt: String, model: String): JSONObject {
        val config = JSONObject().put("maxOutputTokens", MAX_ANSWER_TOKENS).put("responseMimeType", "application/json")
        thinkingLevel(model)?.let { config.put("thinkingConfig", JSONObject().put("thinkingLevel", it)) }
        return JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            .put("generationConfig", config)
    }

    /** The JSON object in the model's text, even when it came wrapped in a code fence or with words around it. */
    fun extractJson(text: String): String? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        return if (start in 0 until end) text.substring(start, end + 1) else null
    }

    fun parse(text: String, fields: List<FieldDef> = FoodFields.FIXED): PhotoFood {
        val json = extractJson(text)?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: throw PhotoAiException("The answer was not readable. Try again, or type the food in.")
        val name = json.optString("name").trim().takeIf { it.isNotEmpty() && it != "null" }
            ?: throw PhotoAiException("The photo was not recognised as food. Try a closer, brighter photo.")
        fun num(key: String): Double = if (json.isNull(key)) 0.0 else json.optDouble(key, 0.0).takeIf { it.isFinite() && it > 0 } ?: 0.0
        val grams = num("serving_size_grams")
        val kcal = num("calories")
        if (kcal <= 0) throw PhotoAiException("No calories came back. Try again, or type the food in.")
        val items = json.optJSONArray("items")?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val n = o.optString("name").trim().takeIf { it.isNotEmpty() && it != "null" } ?: return@mapNotNull null
                PhotoItem(n, o.positive("grams"), o.positive("calories"), o.positive("protein"), o.positive("carbs"), o.positive("fat"), dbId = o.optString("db_id").trim().takeIf { it.isNotEmpty() && it != "null" }.orEmpty())
            }
        }.orEmpty().take(12)
        val ingredients = if (items.isNotEmpty()) items.map { it.label() } else json.optJSONArray("ingredients")?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                val item = arr.optJSONObject(i) ?: return@mapNotNull null
                val n = item.optString("name").trim().takeIf { it.isNotEmpty() && it != "null" } ?: return@mapNotNull null
                val g = item.optDouble("grams", 0.0).takeIf { it.isFinite() && it > 0 }
                if (g != null) n + " " + Math.round(g) + " g" else n
            }
        }.orEmpty().take(12)
        val nutrientJson = json.optJSONObject("nutrients")
        val micro = LinkedHashMap<String, Double>()
        if (nutrientJson != null) {
            for (f in fields.filter { !it.fixed }) {
                val v = if (nutrientJson.isNull(f.aiKey)) 0.0 else nutrientJson.optDouble(f.aiKey, 0.0)
                if (v.isFinite() && v > 0) micro[f.id] = v
            }
        }
        val fatTotal = num("fat")
        return PhotoFood(
            name = name,
            servingGrams = if (grams > 0) grams else 100.0,
            kcal = kcal,
            protein = num("protein"), carbs = num("carbs"), fat = fatTotal,
            fiber = num("fiber"), sugar = num("sugar"), sodiumMg = num("sodium"),
            sat = num("saturated_fat"), mono = num("monounsaturated_fat"), poly = num("polyunsaturated_fat"),
            drink = json.optBoolean("is_drink", false),
            ingredients = ingredients,
            weightGuessed = grams <= 0,
            micro = micro,
            items = items,
            // It is part of the fat, so it cannot be more than the fat.
            cookingFatG = num("cooking_fat_grams").coerceAtMost(fatTotal),
        )
    }

    /**
     * A label answer: numbers are per 100 g and [serving_size_grams] is the printed serving. The result is one serving of the product
     * (or 100 g, marked as guessed, when the pack prints no serving).
     */
    fun parseLabel(text: String, fields: List<FieldDef> = FoodFields.FIXED): PhotoFood {
        val json = extractJson(text)?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: throw PhotoAiException("The answer was not readable. Try again with a closer, brighter photo of the table.")
        val serving = json.positive("serving_size_grams")
        json.put("serving_size_grams", 100.0)
        val per100 = parse(json.toString(), fields).copy(weightGuessed = false)
        return if (serving > 0) per100.atGrams(serving) else per100.copy(weightGuessed = true)
    }

    /** The text of the answer, or an error that says what to do. */
    fun answerText(body: String): String {
        val root = runCatching { JSONObject(body) }.getOrNull() ?: throw PhotoAiException("The answer was not readable.")
        root.optJSONObject("promptFeedback")?.optString("blockReason")?.takeIf { it.isNotEmpty() }
            ?: return candidateText(root)
        throw PhotoAiException("Google did not accept this photo. Try another one.")
    }

    private fun candidateText(root: JSONObject): String {
        val candidate = root.optJSONArray("candidates")?.optJSONObject(0)
            ?: throw PhotoAiException("Google gave no answer. Try again.")
        if (candidate.optString("finishReason") == "MAX_TOKENS") throw PhotoAiException("The answer was cut short. Try again, or use the stronger model.")
        val parts = candidate.optJSONObject("content")?.optJSONArray("parts")
        val text = (0 until (parts?.length() ?: 0)).joinToString("") { parts!!.optJSONObject(it)?.optString("text").orEmpty() }
        if (text.isBlank()) throw PhotoAiException("Google gave an empty answer. Try again.")
        return text
    }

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

    /** Whether another model should be tried after [e]. A slow answer only moves a bigger model to the quicker one, never the other way round. */
    fun shouldTryOther(e: PhotoAiException, strong: Boolean): Boolean = e.busy || e.server || (e.slow && strong)

    /** The models to try, the chosen one first, then the other one (when it is a different model) in case the free allowance of the first is used up. */
    fun modelOrder(chosen: String, other: String): List<String> =
        listOf(chosen, other).map { it.trim() }.filter { it.isNotEmpty() }.distinct()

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

    fun failure(provider: AiProvider, code: Int, body: String, model: String): PhotoAiException = when {
        provider.style == AiStyle.GEMINI -> failure(code, body, model)
        provider == AiProvider.OPENROUTER -> OpenRouterAi.failure(code, body, model)
        else -> AiWire.failure(provider, code, body, model)
    }

    fun answerText(provider: AiProvider, body: String): String =
        if (provider.style == AiStyle.GEMINI) answerText(body) else AiWire.answerText(provider, body)

    /** What went wrong with a request, said so that you know what to do. */
    fun failure(code: Int, body: String, model: String): PhotoAiException = when (code) {
        429 -> PhotoAiException(
            "Gemini's free allowance is used up for now (it resets at 12:30 pm India time). Try the other model, or type the food in.",
        )
        400, 401, 403 -> {
            val detail = runCatching { JSONObject(body).getJSONObject("error").optString("message") }.getOrNull().orEmpty()
            PhotoAiException(
                if ("API key" in detail || code == 403 || code == 401) "Google did not accept the key. Check it in the AI settings."
                else "Google refused the request" + (if (model.isNotBlank()) " (model $model)" else "") + ". Check the model name in the AI settings.",
            )
        }
        404 -> PhotoAiException("Google does not know the model $model. Change its name in the AI settings.")
        else -> PhotoAiException("Google had a problem (error $code). Try again in a minute.")
    }

    /** The answer of [checkKey]: [ok] when both models answered, and one line for each model. */
    data class KeyCheck(val ok: Boolean, val message: String)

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
