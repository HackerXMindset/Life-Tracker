package com.lifetracker.app.data

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Looks a barcode up on Open Food Facts, the free open database of packaged food, or searches it by name. No key and no account; the
 * numbers are typed in by people all over the world, so many Indian products are missing and some entries have mistakes, which is why
 * the check page comes next.
 */
object OpenFoodFacts {
    private val client by lazy {
        OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()
    }

    /** Only the digits of a barcode, so spaces and dashes in a typed number do not matter. */
    fun cleanCode(raw: String): String = OpenFoodFactsRead.cleanCode(raw)

    /** The packaged food for [code], or null when Open Food Facts does not know it or has no numbers for it. */
    suspend fun lookup(code: String): PhotoFood? = withContext(Dispatchers.IO) {
        val digits = cleanCode(code)
        if (digits.length < 6) throw PhotoAiException("That does not look like a barcode number.")
        val request = Request.Builder()
            .url(OpenFoodFactsRead.productUrl(digits))
            .header("User-Agent", "Kairos/1.0 (Android; personal use)")
            .build()
        val (status, body) = try {
            client.newCall(request).execute().use { it.code to it.body?.string().orEmpty() }
        } catch (e: IOException) {
            throw PhotoAiException("Could not reach Open Food Facts. Check the internet and try again.")
        }
        if (status == 404) return@withContext null
        if (status !in 200..299) throw PhotoAiException("Open Food Facts had a problem (error $status). Try again in a minute.")
        parse(body)
    }

    /**
     * Packaged foods whose name matches [query], most scanned first, Indian ones first. Only the typed words are sent. Nothing is
     * searched while typing: this is called when the button is pressed (Open Food Facts asks apps not to search as you type).
     */
    suspend fun search(query: String): List<PackagedHit> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.length < 3) return@withContext emptyList()
        val india = fetchSearch(q, india = true)
        if (india.size >= 8) india else (india + fetchSearch(q, india = false)).distinctBy { it.code }.take(25)
    }

    private fun fetchSearch(q: String, india: Boolean): List<PackagedHit> {
        val request = Request.Builder().url(OpenFoodFactsRead.searchUrl(q, india)).header("User-Agent", "Kairos/1.0 (Android; personal use)").build()
        val (status, body) = try {
            client.newCall(request).execute().use { it.code to it.body?.string().orEmpty() }
        } catch (e: IOException) {
            throw PhotoAiException("Could not reach Open Food Facts. Check the internet and try again.")
        }
        if (status !in 200..299) throw PhotoAiException("Open Food Facts had a problem (error $status). Try again in a minute.")
        return parseSearch(body)
    }

    fun parseSearch(body: String): List<PackagedHit> = OpenFoodFactsRead.parseSearch(body)

    /** The answer of the product API as one serving of food, or null when there is no product or no calories in it. */
    fun parse(body: String): PhotoFood? {
        val f = OpenFoodFactsRead.parse(body) ?: return null
        val per100 = PhotoFood(
            name = f.name, servingGrams = 100.0, kcal = f.kcal, protein = f.protein, carbs = f.carbs, fat = f.fat,
            fiber = f.fiber, sugar = f.sugar, sodiumMg = f.sodiumMg, sat = f.sat, mono = f.mono, poly = f.poly,
            drink = f.drink, ingredients = emptyList(), weightGuessed = false,
        )
        return f.servingGrams?.let { per100.atGrams(it) } ?: per100.copy(weightGuessed = true)
    }
}
