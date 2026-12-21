package com.lifetracker.app.browser

import org.json.JSONObject

/** One message from the browser extension: "this site was in front at [ts]". See docs/browser-extension-protocol.md. */
data class Heartbeat(
    val ts: Long,
    val site: String,
    val audible: Boolean,
    val isPrivate: Boolean,
    val url: String?,
    val title: String?,
) {
    companion object {
        const val PROTOCOL = 1
        const val MAX_SITE = 253
        const val MAX_URL = 2000
        const val MAX_TITLE = 500

        /** Reads the extension's JSON. Returns null for anything that is not a valid version-1 message. */
        fun parse(text: String): Heartbeat? {
            val o = try {
                JSONObject(text)
            } catch (e: Exception) {
                return null
            }
            if (o.optInt("v", -1) != PROTOCOL) return null
            val ts = o.optLong("ts", 0L)
            if (ts <= 0L) return null
            val site = o.optString("site", "").trim().lowercase()
            if (site.isEmpty() || site.length > MAX_SITE || site.any { it.isWhitespace() || it == '/' || it == '\\' }) return null
            return Heartbeat(
                ts = ts,
                site = site,
                audible = o.optBoolean("audible", false),
                isPrivate = o.optBoolean("private", false),
                url = o.optString("url", "").takeIf { it.isNotEmpty() }?.take(MAX_URL),
                title = o.optString("title", "").takeIf { it.isNotEmpty() }?.take(MAX_TITLE),
            )
        }
    }
}
