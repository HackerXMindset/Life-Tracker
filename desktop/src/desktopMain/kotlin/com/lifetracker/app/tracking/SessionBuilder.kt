package com.lifetracker.app.tracking

/**
 * Turns a stream of readings (one every couple of seconds) into blocks of time per program.
 *
 * The rules:
 * - **Idle.** With no key or mouse for [Config.idleMs] (3 minutes, the same as ActivityWatch's default) the block ends at the
 *   moment that limit was crossed. The first minutes of reading still count; the long silence does not.
 * - **Watching.** A reading marked [Reading.watching] (sound playing in the browser in front) is never idle. When the sound stops
 *   and nobody has touched anything, the block ends where the watching did, not 3 minutes after the last key.
 * - **Locked screen, no window, or an ignored program** end the block right away.
 * - **Sleep or a pause in the readings** (more than [Config.gapMs] between two readings) ends the block at the last reading.
 * - **Flicks.** A switch to another program only counts once it has lasted [Config.flickMs]. A quick look at another window and back
 *   stays one block. When a switch does count, it starts at the moment you switched, not later.
 * - **Titles.** A block keeps the title it began with (or none, when [Config.recordTitles] is off). Titles change too often to split on.
 *
 * Not thread safe: use it from one loop.
 */
class SessionBuilder(private val config: Config = Config(), private val ignore: IgnoreList = IgnoreList(emptyList())) {
    class Config(
        val sampleMs: Long = 2_000,
        val idleMs: Long = 180_000,
        val flickMs: Long = 10_000,
        val gapMs: Long = 30_000,
        val minBlockMs: Long = 1_000,
        val recordTitles: Boolean = true,
    )

    private class Open(val process: String, val title: String?, val startMs: Long)
    private class Candidate(val process: String, val title: String?, val sinceMs: Long)

    private var current: Open? = null
    private var candidate: Candidate? = null
    private var lastMs: Long? = null
    /** The last reading that was [Reading.watching]: an idle end never cuts off time before it. */
    private var watchedUntilMs: Long? = null

    /** Feeds one reading taken at [nowMs]. Returns the blocks that this reading finished (usually none). */
    fun add(nowMs: Long, reading: Reading): List<Block> {
        val out = ArrayList<Block>(1)
        val last = lastMs
        if (last != null && nowMs - last > config.gapMs) {
            close(last + config.sampleMs, out)
            candidate = null
            watchedUntilMs = null
        }
        lastMs = nowMs

        val process = reading.process
        val idle = !reading.watching && reading.idleMs >= config.idleMs
        if (process == null || reading.locked || ignore.matches(process) || idle) {
            val end = if (idle && !reading.locked && process != null && !ignore.matches(process)) {
                // The limit was crossed this long before now. (After a sleep that can be well before the last reading.)
                maxOf(nowMs - reading.idleMs + config.idleMs, watchedUntilMs ?: Long.MIN_VALUE)
            } else {
                nowMs
            }
            close(end, out)
            candidate = null
            return out
        }

        if (reading.watching) watchedUntilMs = nowMs
        val title = if (config.recordTitles) reading.title else null
        val cur = current
        if (cur == null) {
            current = Open(process, title, nowMs)
            return out
        }
        if (same(cur.process, process)) {
            candidate = null
            return out
        }
        val cand = candidate
        if (cand != null && same(cand.process, process)) {
            if (nowMs - cand.sinceMs >= config.flickMs) {
                close(cand.sinceMs, out)
                current = Open(cand.process, cand.title, cand.sinceMs)
                candidate = null
            }
        } else {
            candidate = Candidate(process, title, nowMs)
        }
        return out
    }

    /** Ends the open block at [nowMs] (the program is closing, or a new day starts). */
    fun flush(nowMs: Long): List<Block> {
        val out = ArrayList<Block>(1)
        val last = lastMs
        close(if (last != null) minOf(nowMs, last + config.sampleMs) else nowMs, out)
        candidate = null
        lastMs = null
        watchedUntilMs = null
        return out
    }

    /** The block still open, as it stands at [nowMs], for showing "now" on a screen. Does not end it. */
    fun peek(nowMs: Long): Block? = current?.let { Block(it.startMs, maxOf(it.startMs, nowMs), it.process, it.title) }

    private fun close(endMs: Long, out: MutableList<Block>) {
        val cur = current ?: return
        current = null
        val end = maxOf(endMs, cur.startMs)
        if (end - cur.startMs >= config.minBlockMs) out += Block(cur.startMs, end, cur.process, cur.title)
    }

    private fun same(a: String, b: String) = a.equals(b, ignoreCase = true)
}
