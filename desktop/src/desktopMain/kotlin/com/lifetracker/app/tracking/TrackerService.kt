package com.lifetracker.app.tracking

import com.lifetracker.app.data.ActivityDao
import com.lifetracker.app.data.ProgramBlockEntity
import com.lifetracker.app.timeline.DayView
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Looks at the computer every couple of seconds, joins what it sees into blocks (SessionBuilder) and saves them.
 *
 * A block is normally saved when it ends. A long one is also saved while it is still going, and that row is lengthened every
 * [checkpointMs], so a crash or power cut loses at most about a minute, never a whole afternoon.
 */
class TrackerService(
    private val reader: WindowReader,
    private val dao: ActivityDao,
    private val clock: () -> Long = System::currentTimeMillis,
    private val sampleMs: Long = SessionBuilder.Config().sampleMs,
    private val checkpointMs: Long = 60_000,
    initial: Settings = Settings(),
) {
    data class Settings(
        val paused: Boolean = false,
        val ignoredPrograms: List<String> = emptyList(),
        val recordTitles: Boolean = true,
        /** Keep counting while a video plays in the browser in front, even with no key presses. */
        val countVideos: Boolean = true,
    )

    data class State(
        val paused: Boolean = false,
        /** The block going on right now, as it stands. Null when nothing is being counted (idle, locked, paused). */
        val now: Block? = null,
        /** Set when the last save failed (full disk, locked file). Tracking carries on. */
        val saveError: String? = null,
    )

    /** Says whether the browser's front tab is playing sound right now. Set by the app once the browser link exists. */
    @Volatile
    var playing: () -> Boolean = { false }

    private val lock = Mutex()
    private var settings = initial
    private var builder = newBuilder()
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    /** The row of the block still open, if it has been saved already: (id, startMs, process). */
    private var openRow: Triple<Long, Long, String>? = null
    private var lastCheckpointMs = 0L

    private fun newBuilder() = SessionBuilder(
        SessionBuilder.Config(sampleMs = sampleMs, recordTitles = settings.recordTitles),
        IgnoreList(settings.ignoredPrograms),
    )

    /** Takes one look and saves what it finished. The loop in [run] calls this; tests call it by hand. */
    suspend fun tick() = lock.withLock {
        val now = clock()
        if (settings.paused) {
            save(builder.flush(now))
            _state.value = _state.value.copy(paused = true, now = null)
            return@withLock
        }
        val finished = builder.add(now, markWatching(reader.read()))
        save(finished)
        checkpoint(now)
        _state.value = _state.value.copy(paused = false, now = builder.peek(now))
    }

    private fun markWatching(r: Reading): Reading {
        val process = r.process ?: return r
        if (!settings.countVideos || !DayView.isBrowser(process) || !playing()) return r
        return Reading(process, r.title, r.idleMs, r.locked, watching = true)
    }

    /**
     * Saves and lets go of the open block, then runs [action] with tracking held still: for deleting records, so nothing held
     * here is written back into what was just removed. Counting starts afresh at the next look.
     */
    suspend fun <T> holdStill(action: suspend () -> T): T = lock.withLock {
        save(builder.flush(clock()))
        openRow = null
        builder = newBuilder()
        _state.value = _state.value.copy(now = null)
        action()
    }

    /** Applies new settings. Anything open is ended first, so a changed ignore list takes effect cleanly. */
    suspend fun apply(new: Settings) = lock.withLock {
        if (new == settings) return@withLock
        save(builder.flush(clock()))
        settings = new
        builder = newBuilder()
        _state.value = _state.value.copy(paused = new.paused, now = null)
    }

    /** Ends and saves what is open. Call when the app quits. */
    suspend fun stop() = lock.withLock {
        save(builder.flush(clock()))
        _state.value = _state.value.copy(now = null)
    }

    /** The loop: look, wait, look. Ends when cancelled, saving what is open. */
    suspend fun run() {
        try {
            while (true) {
                tick()
                delay(sampleMs)
            }
        } finally {
            withContext(NonCancellable) { stop() }
        }
    }

    private suspend fun save(blocks: List<Block>) {
        for (b in blocks) {
            try {
                val open = openRow
                if (open != null && open.second == b.startMs && open.third == b.process) {
                    dao.setBlockEnd(open.first, b.endMs)
                    openRow = null
                } else {
                    dao.insertBlock(ProgramBlockEntity(startMs = b.startMs, endMs = b.endMs, process = b.process, title = b.title))
                }
                _state.value = _state.value.copy(saveError = null)
            } catch (e: Exception) {
                _state.value = _state.value.copy(saveError = e.message ?: e.javaClass.simpleName)
            }
        }
    }

    private suspend fun checkpoint(nowMs: Long) {
        val cur = builder.peek(nowMs) ?: return
        if (nowMs - lastCheckpointMs < checkpointMs || cur.durationMs < checkpointMs) return
        try {
            val open = openRow
            if (open != null && open.second == cur.startMs && open.third == cur.process) {
                dao.setBlockEnd(open.first, cur.endMs)
            } else {
                val id = dao.insertBlock(ProgramBlockEntity(startMs = cur.startMs, endMs = cur.endMs, process = cur.process, title = cur.title))
                openRow = Triple(id, cur.startMs, cur.process)
            }
            lastCheckpointMs = nowMs
            _state.value = _state.value.copy(saveError = null)
        } catch (e: Exception) {
            _state.value = _state.value.copy(saveError = e.message ?: e.javaClass.simpleName)
        }
    }
}
