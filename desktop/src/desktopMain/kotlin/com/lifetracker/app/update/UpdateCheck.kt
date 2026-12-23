package com.lifetracker.app.update

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import org.json.JSONObject

/**
 * Is there a newer build on the download page? Asked only when the person presses the button. The request carries nothing about
 * them or their records. Installing is a second button (see [Updater]).
 */
object UpdateCheck {
    /** Where the person downloads from. */
    const val PAGE = "https://github.com/HackerXMindset/Life-Tracker/releases/tag/windows-latest"
    const val API = "https://api.github.com/repos/HackerXMindset/Life-Tracker/releases/tags/windows-latest"

    const val SETUP_NAME = "Kairos-Windows-Setup.exe"
    private const val DOWNLOADS = "https://github.com/HackerXMindset/Life-Tracker/releases/download/"

    /** The installer on the download page: where it is, how big, and its SHA-256 when GitHub states one. */
    data class Setup(val url: String, val size: Long, val sha256: String?)

    sealed interface Result {
        data class Newer(val version: String, val setup: Setup? = null) : Result
        data object UpToDate : Result
        /** A run from the source code has no version to compare. */
        data class NoOwnVersion(val latest: String) : Result
        data class Failed(val why: String) : Result
    }

    /** The version the release page states, such as `0.1.43`, or null when it states none. */
    fun latestIn(releaseJson: String): String? {
        val body = runCatching { JSONObject(releaseJson).optString("body") }.getOrNull() ?: return null
        return Regex("""\bversion (\d+(?:\.\d+)+)""").find(body)?.groupValues?.get(1)
    }

    /** The installer among the release's files. Only a download from this project's own releases is accepted. */
    fun setupIn(releaseJson: String): Setup? = runCatching {
        val assets = JSONObject(releaseJson).optJSONArray("assets") ?: return null
        (0 until assets.length()).map { assets.getJSONObject(it) }
            .firstOrNull { it.optString("name") == SETUP_NAME }
            ?.let { a ->
                val url = a.optString("browser_download_url")
                val size = a.optLong("size")
                val sha = a.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")
                Setup(url, size, sha).takeIf { url.startsWith(DOWNLOADS, ignoreCase = true) && size > 0 }
            }
    }.getOrNull()

    /** Compares number by number, so 0.1.100 is newer than 0.1.99. Null when either is not a version. */
    fun isNewer(latest: String, current: String): Boolean? {
        fun parts(v: String): List<Int>? = v.split('.').map { it.toIntOrNull() ?: return null }
        val a = parts(latest) ?: return null
        val b = parts(current) ?: return null
        for (i in 0 until maxOf(a.size, b.size)) {
            val d = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
            if (d != 0) return d > 0
        }
        return false
    }

    /** Asks and compares. [fetch] returns the release as GitHub's JSON, or throws. */
    fun check(current: String, fetch: () -> String = ::fetchRelease): Result {
        val json = try {
            fetch()
        } catch (e: Exception) {
            return Result.Failed(e.message ?: e.javaClass.simpleName)
        }
        val latest = latestIn(json) ?: return Result.Failed("the download page does not say which version it holds")
        return when (isNewer(latest, current)) {
            true -> Result.Newer(latest, setupIn(json))
            false -> Result.UpToDate
            null -> Result.NoOwnVersion(latest)
        }
    }

    private fun fetchRelease(): String {
        val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build()
        val request = HttpRequest.newBuilder(URI(API))
            .timeout(Duration.ofSeconds(15))
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Kairos")
            .build()
        val response = client.send(request, HttpResponse.BodyHandlers.ofString())
        check(response.statusCode() == 200) { "GitHub answered ${response.statusCode()}" }
        return response.body()
    }
}
