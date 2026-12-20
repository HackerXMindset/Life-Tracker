package com.lifetracker.app.desktop

/** The names the Windows app shows about itself. */
object AppInfo {
    const val NAME = "Kairos"
    const val WINDOW_TITLE = "Kairos"
    /** The packaged app's version (set by the build, see `appVersion` in `desktop/build.gradle.kts`); "dev" when run from the source. */
    val VERSION: String = System.getProperty("jpackage.app-version") ?: "dev"
}
