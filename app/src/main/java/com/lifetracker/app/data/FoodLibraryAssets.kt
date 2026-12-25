package com.lifetracker.app.data

import android.content.Context

@Volatile
private var cached: FoodLibraryData? = null
private val lock = Any()

/** The built-in food list, read from the app's assets the first time and kept in memory. */
fun FoodLibrary.get(context: Context): FoodLibraryData = cached ?: synchronized(lock) {
    cached ?: run {
        val assets = context.applicationContext.assets
        load { name -> runCatching { assets.open(name).bufferedReader().use { it.readText() } }.getOrNull() }.also { cached = it }
    }
}
