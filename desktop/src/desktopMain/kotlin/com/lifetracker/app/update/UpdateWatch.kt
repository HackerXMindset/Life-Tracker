package com.lifetracker.app.update

/** The daily look for a new version: it only says so. Installing stays a button the person presses. */
object UpdateWatch {
    /** Long enough after starting that sign-in is over and the network is likely up. */
    const val FIRST_MS = 120_000L
    const val EVERY_MS = 24 * 3_600_000L

    /** The version worth a notification: a newer one not announced before ([seen]). Null otherwise. */
    fun toAnnounce(result: UpdateCheck.Result, seen: String): String? = (result as? UpdateCheck.Result.Newer)?.version?.takeIf { it != seen }

    fun words(version: String): String = "Version $version is out. Open Settings, then General, to install it."
}
