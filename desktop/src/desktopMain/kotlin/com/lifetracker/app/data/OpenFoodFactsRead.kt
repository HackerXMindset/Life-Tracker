package com.lifetracker.app.data

import java.net.URLEncoder
import org.json.JSONObject

/** A packaged food as Open Food Facts knows it, per 100 g (or ml for a drink). */
data class PackagedFood(
    val name: String,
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
    /** The weight of one serving, or null when the entry does not say. */
    val servingGrams: Double?,
)

/** One product of a search: enough to choose from. The numbers come from the barcode look-up once it is chosen. */
data class PackagedHit(val code: String, val name: String, val kcal: Double)

/** The addresses of Open Food Facts and how its answers are read. No networking here, so the phone and the PC share it. */
object OpenFoodFactsRead {
    /** Only the digits of a barcode, so spaces and dashes in a typed number do not matter. */
    fun cleanCode(raw: String): String = raw.filter { it.isDigit() }

    fun productUrl(digits: String): String =
        "https://world.openfoodfacts.org/api/v2/product/$digits.json?fields=product_name,brands,nutriments,serving_quantity,quantity"

    fun searchUrl(words: String, india: Boolean): String {
        val url = "https://world.openfoodfacts.org/cgi/search.pl?search_terms=" + URLEncoder.encode(words, "UTF-8") +
            "&search_simple=1&action=process&json=1&page_size=25&sort_by=unique_scans_n&fields=code,product_name,brands,nutriments"
        return if (india) "$url&tagtype_0=countries&tag_contains_0=contains&tag_0=india" else url
    }

    /** "Brand product" for a product of the API, "Packaged food" when it has neither. */
    fun productName(product: JSONObject): String {
        val brand = product.optString("brands").split(',').firstOrNull()?.trim().orEmpty()
        val title = product.optString("product_name").trim()
        return when {
            title.isEmpty() && brand.isEmpty() -> "Packaged food"
            title.isEmpty() -> brand
            brand.isEmpty() || title.contains(brand, ignoreCase = true) -> title
            else -> "$brand $title"
        }
    }

    /** The products of a search answer that have a barcode, a name and calories (a number over 950 in 100 g is a mistake). */
    fun parseSearch(body: String): List<PackagedHit> {
        val list = runCatching { JSONObject(body).optJSONArray("products") }.getOrNull() ?: return emptyList()
        val out = ArrayList<PackagedHit>()
        for (i in 0 until list.length()) {
            val product = list.optJSONObject(i) ?: continue
            val code = cleanCode(product.optString("code"))
            val n = product.optJSONObject("nutriments") ?: continue
            val kcal = kcalPer100(n) ?: continue
            if (code.length < 6 || kcal > 950) continue
            if (product.optString("product_name").isBlank() && product.optString("brands").isBlank()) continue
            out += PackagedHit(code, productName(product), kcal)
        }
        return out.distinctBy { it.code }
    }

    private fun num(n: JSONObject, key: String): Double? {
        if (!n.has(key) || n.isNull(key)) return null
        val v = n.optDouble(key, Double.NaN)
        return if (v.isFinite() && v >= 0) v else null
    }

    private fun kcalPer100(n: JSONObject): Double? = num(n, "energy-kcal_100g") ?: num(n, "energy_100g")?.let { it / 4.184 }

    /** The answer of the product API, or null when there is no product or no calories in it. */
    fun parse(body: String): PackagedFood? {
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return null
        if (root.optInt("status", 0) != 1) return null
        val product = root.optJSONObject("product") ?: return null
        val n = product.optJSONObject("nutriments") ?: return null
        val kcal = kcalPer100(n) ?: return null
        return PackagedFood(
            name = productName(product), kcal = kcal,
            protein = num(n, "proteins_100g") ?: 0.0, carbs = num(n, "carbohydrates_100g") ?: 0.0, fat = num(n, "fat_100g") ?: 0.0,
            fiber = num(n, "fiber_100g") ?: 0.0, sugar = num(n, "sugars_100g") ?: 0.0,
            sodiumMg = num(n, "sodium_100g")?.let { it * 1000 } ?: num(n, "salt_100g")?.let { it * 400 } ?: 0.0,
            sat = num(n, "saturated-fat_100g") ?: 0.0, mono = num(n, "monounsaturated-fat_100g") ?: 0.0,
            poly = num(n, "polyunsaturated-fat_100g") ?: 0.0,
            drink = Regex("""\d\s*(ml|cl|dl|l)\b""", RegexOption.IGNORE_CASE).containsMatchIn(product.optString("quantity")),
            servingGrams = product.optString("serving_quantity").toDoubleOrNull()?.takeIf { it > 0 && it.isFinite() },
        )
    }
}
