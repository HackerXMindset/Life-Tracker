package com.lifetracker.app.browser

/** A stretch of time on one site. */
data class Visit(
    val startMs: Long,
    val endMs: Long,
    val site: String,
    val url: String?,
    val title: String?,
    val isPrivate: Boolean,
    val audibleMs: Long,
) {
    val durationMs: Long get() = endMs - startMs
}

/**
 * Joins heartbeats into visits, the way SessionBuilder joins window readings into blocks.
 * A visit goes on while beats for the same site keep coming. It ends when the site changes (at the moment of the new beat), or
 * when no beat comes for [Config.gapMs] (then at the last beat: time after it is not counted, so a closed or crashed browser
 * never makes a long visit). Visits shorter than [Config.minVisitMs] are dropped.
 */
class VisitBuilder(private val config: Config = Config()) {
    data class Config(
        /** The extension beats every 30 s, so 2.5 beats of silence means it stopped. */
        val gapMs: Long = 75_000,
        val minVisitMs: Long = 1_000,
    )

    private class Open(val start: Long, val site: String, val url: String?, val title: String?, val isPrivate: Boolean) {
        var last: Long = start
        var lastAudible: Boolean = false
        var audibleMs: Long = 0
    }

    private var cur: Open? = null

    /** Adds a beat and returns the visits that ended because of it. */
    fun add(b: Heartbeat): List<Visit> {
        val c = cur
        if (c == null) {
            cur = start(b)
            return emptyList()
        }
        if (b.ts < c.last) return emptyList() // arrived out of order
        val done = mutableListOf<Visit>()
        if (b.ts - c.last > config.gapMs) {
            finish(c, c.last)?.let(done::add)
            cur = start(b)
        } else if (b.site != c.site || b.isPrivate != c.isPrivate) {
            finish(c, b.ts)?.let(done::add)
            cur = start(b)
        } else {
            if (c.lastAudible) c.audibleMs += b.ts - c.last
            c.last = b.ts
            c.lastAudible = b.audible
        }
        return done
    }

    /** Ends the visit in progress at its last beat (when the app closes, or the person pauses tracking). */
    fun flush(): List<Visit> {
        val c = cur ?: return emptyList()
        cur = null
        return listOfNotNull(finish(c, c.last))
    }

    /** The visit in progress as it stands now, for showing "now on ...". Null when there is none. */
    fun peek(): Visit? = cur?.let { toVisit(it, it.last) }

    private fun start(b: Heartbeat): Open = Open(b.ts, b.site, b.url, b.title, b.isPrivate).also { it.lastAudible = b.audible }

    private fun finish(c: Open, end: Long): Visit? = toVisit(c, end).takeIf { it.durationMs >= config.minVisitMs }

    private fun toVisit(c: Open, end: Long) = Visit(c.start, end, c.site, c.url, c.title, c.isPrivate, c.audibleMs)
}
