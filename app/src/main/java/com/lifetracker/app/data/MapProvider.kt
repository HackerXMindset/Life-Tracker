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

    fun setReplay3d(context: Context, on: Boolean) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(REPLAY_3D, on).apply()
}

/** Links that hand a spot to another app. */
object MapLinks {
    /** A web link that Google Maps opens (the app when it is installed, else the browser) at [lat], [lng] with a pin. */
    fun googleMaps(lat: Double, lng: Double): String =
        "https://www.google.com/maps/search/?api=1&query=" + String.format(Locale.ENGLISH, "%.6f,%.6f", lat, lng)
}
