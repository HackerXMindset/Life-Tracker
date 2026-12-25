package com.lifetracker.app.food

import com.lifetracker.app.data.FoodLibrary
import com.lifetracker.app.data.FoodLibraryData

/** The phone's food list and photos, packed into the app by the build. */
object FoodAssets {
    /** Read the first time Food is opened, then kept. */
    val library: FoodLibraryData by lazy { FoodLibrary.load { name -> bytes(name)?.toString(Charsets.UTF_8) } }

    fun bytes(path: String): ByteArray? = FoodAssets::class.java.getResourceAsStream("/$path")?.use { it.readBytes() }
}
