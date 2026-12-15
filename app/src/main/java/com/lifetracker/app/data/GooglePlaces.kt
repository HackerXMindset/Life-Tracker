package com.lifetracker.app.data

import android.content.Context
import android.content.pm.PackageManager
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Names of the businesses and landmarks around a spot, from Google Places (the "Nearby Search" of Places API (New)). Only used when you
 * switched it on in Settings > Maps; it sends the coordinates of a stop you have not named (nothing else) and this app's key.
 */
object GooglePlaces {
    /** How far from the spot a Google place may be to be offered (GPS drifts a few tens of metres). */
    const val RADIUS_M = 100.0
    private const val URL_NEARBY = "https://places.googleapis.com/v1/places:searchNearby"

    /** The request body: the closest places within [RADIUS_M] of the spot, names in [lang] when Google has them. */
    fun requestBody(lat: Double, lng: Double, lang: String): String {
        val circle = JSONObject().put("center", JSONObject().put("latitude", lat).put("longitude", lng)).put("radius", RADIUS_M)
        val o = JSONObject()
            .put("maxResultCount", 10)
            .put("rankPreference", "DISTANCE")
            .put("locationRestriction", JSONObject().put("circle", circle))
        if (lang.isNotEmpty()) o.put("languageCode", lang)
        return o.toString()
    }

    /** The named places in a Places answer, nearest first, with a plain word for the kind ("Cafe", "Pharmacy"). Garbage gives nothing. */
    fun parse(json: String, lat: Double, lng: Double): List<PlaceNames.Suggestion> = try {
        val places = JSONObject(json).optJSONArray("places")
        val found = ArrayList<PlaceNames.Suggestion>()
        if (places != null) {
            for (i in 0 until places.length()) {
                val p = places.getJSONObject(i)
                val name = p.optJSONObject("displayName")?.optString("text", "").orEmpty().trim()
                if (name.isEmpty()) continue
                val kind = p.optJSONObject("primaryTypeDisplayName")?.optString("text", "").orEmpty().trim()
                val where = p.optJSONObject("location")
                val d = if (where != null && where.has("latitude") && where.has("longitude")) {
                    PlaceRules.distanceM(lat, lng, where.getDouble("latitude"), where.getDouble("longitude"))
                } else {
                    RADIUS_M
                }
                found += PlaceNames.Suggestion(name, PlaceNames.Source.NEARBY, d, kind)
            }
        }
        val seen = HashSet<String>()
        found.sortedBy { it.distanceM }.filter { seen.add(it.name.lowercase()) }
    } catch (e: Exception) {
        emptyList()
    }

    /** What Google said when something went wrong, in a few words for the settings page. */
    fun errorText(code: Int, body: String): String {
        val message = runCatching { JSONObject(body).optJSONObject("error")?.optString("message", "").orEmpty() }.getOrDefault("")
        val short = message.lineSequence().firstOrNull().orEmpty().take(160)
        return "Google said $code" + (if (short.isNotEmpty()) ": $short" else "")
    }

    /** The places around the spot, or an empty list (the reason is kept for the settings page). Needs the switch on and a key. */
    suspend fun nearby(context: Context, lat: Double, lng: Double, lang: String): List<PlaceNames.Suggestion> = withContext(Dispatchers.IO) {
        if (!MapProvider.googlePlaces(context)) return@withContext emptyList()
        val key = MapProvider.key(context) ?: return@withContext emptyList()
        try {
            val c = URL(URL_NEARBY).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 10_000
                c.readTimeout = 15_000
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.setRequestProperty("X-Goog-Api-Key", key)
                c.setRequestProperty("X-Goog-FieldMask", "places.displayName,places.primaryTypeDisplayName,places.location")
                // A key that is limited to this app only answers when it is told which app is asking.
                c.setRequestProperty("X-Android-Package", context.packageName)
                certSha1(context)?.let { c.setRequestProperty("X-Android-Cert", it) }
                c.outputStream.use { it.write(requestBody(lat, lng, lang).toByteArray(Charsets.UTF_8)) }
                val code = c.responseCode
                val text = (if (code in 200..299) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
                if (code !in 200..299) {
                    MapProvider.setPlacesNote(context, errorText(code, text))
                    return@withContext emptyList()
                }
                val out = parse(text, lat, lng)
                MapProvider.setPlacesNote(context, "Last lookup worked: " + out.size + (if (out.size == 1) " place" else " places") + " found")
                out
            } finally {
                c.disconnect()
            }
        } catch (e: Exception) {
            MapProvider.setPlacesNote(context, "Could not reach Google (" + (e.message ?: e.javaClass.simpleName) + ")")
            emptyList()
        }
    }

    /** The SHA-1 fingerprint of the key this app is signed with, as 40 capital hex letters, or null. */
    @Suppress("DEPRECATION")
    fun certSha1(context: Context): String? = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val signer = info.signingInfo?.apkContentsSigners?.firstOrNull() ?: return null
        MessageDigest.getInstance("SHA-1").digest(signer.toByteArray()).joinToString("") { "%02X".format(it) }
    }.getOrNull()
}
