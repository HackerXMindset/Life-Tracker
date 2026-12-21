package com.lifetracker.app.browser

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import java.io.File
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** One page visit read from the browser's own history file. */
data class HistoryVisit(
    val timeMs: Long,
    val site: String,
    /** Address without ?query and #part. */
    val page: String,
    val title: String,
    /** How long the page stayed open, as the browser noted it. 0 when the browser did not note it. */
    val durationMs: Long,
)

/**
 * The backup route for when the extension is not installed: read Brave's (or Chrome's) history file.
 * Less exact than the extension: the history file says a page was opened and (sometimes) how long it stayed, not how long it was
 * in front or whether you were at the computer. The file is locked while the browser runs, so a copy is read, never the original.
 * The file's table layout is the browser's own and may change; any problem gives an empty list, never a crash.
 */
object BraveHistory {
    /** Chromium counts microseconds from 1601-01-01. */
    private const val EPOCH_DIFF_MS = 11_644_473_600_000L

    fun chromeTimeToMs(chromeMicros: Long): Long = chromeMicros / 1000 - EPOCH_DIFF_MS

    fun msToChromeTime(ms: Long): Long = (ms + EPOCH_DIFF_MS) * 1000

    /** The usual places of the history file on Windows, for the browsers this app knows. Only those that exist. */
    fun findHistoryFiles(localAppData: String? = System.getenv("LOCALAPPDATA")): List<File> {
        if (localAppData.isNullOrBlank()) return emptyList()
        val roots = listOf(
            "BraveSoftware/Brave-Browser/User Data",
            "Google/Chrome/User Data",
            "Microsoft/Edge/User Data",
        )
        return roots.flatMap { root ->
            val dir = File(localAppData, root)
            val profiles = dir.listFiles { f -> f.isDirectory && (f.name == "Default" || f.name.startsWith("Profile ")) }.orEmpty()
            profiles.map { File(it, "History") }.filter { it.isFile }
        }
    }

    /** Visits from [sinceMs] on, oldest first. Reads a copy of [historyFile]. */
    fun readVisits(historyFile: File, sinceMs: Long): List<HistoryVisit> {
        if (!historyFile.isFile) return emptyList()
        val copy = try {
            Files.createTempFile("kairos-history", ".db").toFile()
        } catch (e: Exception) {
            return emptyList()
        }
        return try {
            Files.copy(historyFile.toPath(), copy.toPath(), StandardCopyOption.REPLACE_EXISTING)
            query(copy, sinceMs)
        } catch (e: Exception) {
            emptyList()
        } finally {
            copy.delete()
            File(copy.path + "-journal").delete()
            File(copy.path + "-wal").delete()
        }
    }

    private fun query(db: File, sinceMs: Long): List<HistoryVisit> {
        val conn = BundledSQLiteDriver().open(db.absolutePath)
        try {
            val out = mutableListOf<HistoryVisit>()
            conn.prepare(
                "SELECT v.visit_time, v.visit_duration, u.url, u.title FROM visits v JOIN urls u ON u.id = v.url " +
                    "WHERE v.visit_time >= ? ORDER BY v.visit_time",
            ).use { st ->
                st.bindLong(1, msToChromeTime(sinceMs))
                while (st.step()) {
                    val address = st.getText(2)
                    val parsed = parseAddress(address) ?: continue
                    out += HistoryVisit(
                        timeMs = chromeTimeToMs(st.getLong(0)),
                        site = parsed.first,
                        page = parsed.second,
                        title = if (st.isNull(3)) "" else st.getText(3),
                        durationMs = (st.getLong(1) / 1000).coerceAtLeast(0),
                    )
                }
            }
            return out
        } finally {
            conn.close()
        }
    }

    /** (site, address without query or hash) for an ordinary web address; null for anything else (settings pages, files...). */
    fun parseAddress(address: String): Pair<String, String>? {
        val u = try {
            URI(address)
        } catch (e: Exception) {
            return null
        }
        val scheme = u.scheme?.lowercase()
        val host = u.host?.lowercase()
        if ((scheme != "http" && scheme != "https") || host.isNullOrEmpty()) return null
        val port = if (u.port != -1) ":${u.port}" else ""
        return host to "$scheme://$host$port${u.rawPath.orEmpty()}"
    }
}
