package com.lifetracker.app.data

import android.content.Context
import android.content.pm.PackageManager
import java.util.Locale

/** Which map the app draws: the built-in one (OpenFreeMap, no account) or, when a key was built in and you switched it on, Google's satellite view. */
object MapProvider {
    private const val PREFS = "map_provider"
    private const val GOOGLE = "google"
    private const val REPLAY_3D = "replay_3d"
    private const val REPLAY_3D_GOOGLE = "replay_3d_google"
    private const val PLACES = "google_places"
    private const val PLACES_NOTE = "google_places_note"
    private const val REPLAY_ENGINE = "replay_3d_engine"
    private const val FLYOVER_SATELLITE = "flyover_satellite"
    private const val KEY_META = "com.google.android.geo.API_KEY"

    /** The Google Maps key the build put into the app, or null when there is none. */
    fun key(context: Context): String? = runCatching {
        val info = context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
        info.metaData?.getString(KEY_META)?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    /** True when this build has a Google Maps key, so the switch can be offered. */
    fun googleAvailable(context: Context): Boolean = key(context) != null

    /** True when the Google map is both wanted and possible. */
    fun useGoogle(context: Context): Boolean =
        googleAvailable(context) && context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(GOOGLE, false)

    fun setGoogle(context: Context, on: Boolean) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(GOOGLE, on).apply()

    /** True when the replay should open in the 3D view (only ever used when [useGoogle] is true). */
    fun replay3d(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(REPLAY_3D, false)

    /** True when the 3D replay should use Google's 3D map (needs a billing-enabled Google project) instead of the free web terrain map. */
    fun replay3dGoogle(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(REPLAY_3D_GOOGLE, false)

    fun setReplay3dGoogle(context: Context, on: Boolean) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(REPLAY_3D_GOOGLE, on).apply()

    /**
     * Which engine the replay's 3D button uses: [ENGINE_FLYOVER] (Google's map, dark or satellite, tilted and turning with you, no extra
     * Google service), [ENGINE_WEB] (free terrain map in a web view) or [ENGINE_GOOGLE_3D] (Google's 3D SDK, needs billing). Not chosen yet:
     * the flyover when Google's map is on, otherwise the free web map (or Google 3D for anyone who had picked it before).
     */
    fun replay3dEngine(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val chosen = prefs.getString(REPLAY_ENGINE, null)
        if (chosen != null && (chosen == ENGINE_FLYOVER || chosen == ENGINE_WEB || chosen == ENGINE_GOOGLE_3D)) return chosen
        return when {
            prefs.getBoolean(REPLAY_3D_GOOGLE, false) -> ENGINE_GOOGLE_3D
            useGoogle(context) -> ENGINE_FLYOVER
            else -> ENGINE_WEB
        }
    }

    fun setReplay3dEngine(context: Context, engine: String) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(REPLAY_ENGINE, engine).apply()

    /** True when stop names are also looked up in Google Places (own switch, off by default; only with a key built in). */
    fun googlePlaces(context: Context): Boolean =
        googleAvailable(context) && context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(PLACES, false)

    fun setGooglePlaces(context: Context, on: Boolean) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(PLACES, on).apply()

    /** What the last Google Places lookup did (worked, or why not), for the settings page. */
    fun placesNote(context: Context): String =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(PLACES_NOTE, "").orEmpty()

    fun setPlacesNote(context: Context, note: String) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(PLACES_NOTE, note).apply()

    /** True when the flyover replay shows Google's satellite pictures instead of the dark map. */
    fun flyoverSatellite(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(FLYOVER_SATELLITE, false)

    fun setFlyoverSatellite(context: Context, on: Boolean) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(FLYOVER_SATELLITE, on).apply()

    const val ENGINE_FLYOVER = "flyover"
    const val ENGINE_WEB = "web"
    const val ENGINE_GOOGLE_3D = "google3d"

    fun setReplay3d(context: Context, on: Boolean) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(REPLAY_3D, on).apply()
}

/** Links that hand a spot to another app. */
object MapLinks {
    /** A web link that Google Maps opens (the app when it is installed, else the browser) at [lat], [lng] with a pin. */
    fun googleMaps(lat: Double, lng: Double): String =
        "https://www.google.com/maps/search/?api=1&query=" + String.format(Locale.ENGLISH, "%.6f,%.6f", lat, lng)
}
