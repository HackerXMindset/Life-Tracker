package com.lifetracker.app.desktop

import java.io.File

/** Where the app keeps its files: `%APPDATA%\Kairos`. */
object AppDirs {
    fun base(): File {
        val root = System.getenv("APPDATA")?.takeIf { it.isNotBlank() } ?: (System.getProperty("user.home") + File.separator + ".config")
        return File(root, "Kairos")
    }
}
