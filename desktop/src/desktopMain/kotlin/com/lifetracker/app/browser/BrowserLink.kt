package com.lifetracker.app.browser

import com.lifetracker.app.data.ActivityDao
import com.lifetracker.app.data.SiteVisitEntity
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The whole browser connection: the listener on 127.0.0.1, the pairing code, joining heartbeats into visits and saving them.
 * Like program blocks, a visit is saved when it ends, and a long one is also saved while it goes on and lengthened.
 */
class BrowserLink(
    private val dao: ActivityDao,
    private val codeFile: File,
    private val port: Int = BrowserServer.DEFAULT_PORT,
    private val clock: () -> Long = System::currentTimeMillis,
    private val gapMs: Long = VisitBuilder.Config().gapMs,
    private val checkpointMs: Long = 30_000,
) {
    data class State(
        val listening: Boolean = false,
        /** The port asked for, shown on screen so the extension can be set to the same one. */
        val port: Int = BrowserServer.DEFAULT_PORT,
        val code: String = "",
        val currentSite: String? = null,
        val lastBeatMs: Long? = null,
        val saveError: String? = null,
    )

    data class Settings(val paused: Boolean = false, val recordTitles: Boolean = true)

    private val lock = Mutex()
    private val builder = VisitBuilder(VisitBuilder.Config(gapMs = gapMs))
    private var settings = Settings()
    private val _state = MutableStateFlow(State(port = port))
    val state: StateFlow<State> = _state

    private var server: BrowserServer? = null
    private var scope: CoroutineScope? = null
    private var consumer: Job? = null
    private var queue = Channel<Heartbeat>(Channel.BUFFERED)

    /** Until when the last beat's "playing sound" is believed: as long as a visit survives without a beat. */
    @Volatile
    private var audibleUntilMs = 0L

    /** The browser's front tab was playing sound at the last beat, and that beat is recent. */
    fun isPlaying(): Boolean = clock() < audibleUntilMs

    /** The version of the extension in the app's folder; the extension reloads itself when its own differs. */
    @Volatile
    var extensionVersion: String? = null

    /** (row id, start) of the open visit, once it has been saved. */
    private var openRow: Pair<Long, Long>? = null
    private var lastCheckpointMs = 0L

    @Synchronized
    fun start() {
        if (scope != null) return
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        scope = s
        queue = Channel(Channel.BUFFERED)
        val q = queue
        consumer = s.launch { for (beat in q) handle(beat) }
        s.launch { while (true) { delay(WATCH_MS); watch() } }
        openServer(PairingCode.loadOrCreate(codeFile))
    }

    /** Makes a new pairing code. An extension paired with the old one is refused until the new code is pasted in. */
    @Synchronized
    fun renewCode() {
        if (scope == null) return
        server?.stop()
        openServer(PairingCode.renew(codeFile))
    }

    suspend fun apply(new: Settings) = lock.withLock {
        if (new == settings) return@withLock
        val recordingPreferenceChanged = new.recordTitles != settings.recordTitles
        settings = new
        // VisitBuilder keeps the title and URL from the first heartbeat. Close that visit at a
        // preference boundary so beats received after recording is disabled cannot save stale metadata.
        if (new.paused || recordingPreferenceChanged) save(builder.flush())
        if (new.paused) audibleUntilMs = 0L
        publish(null)
    }

    /** The same as the tracker's: save and let go of the open visit, then run [action] while no beat can be handled. */
    suspend fun <T> holdStill(action: suspend () -> T): T = lock.withLock {
        save(builder.flush())
        openRow = null
        publish(null)
        action()
    }

    /** Stops listening, handles what already arrived, and saves the open visit. */
    suspend fun stop() {
        val s = synchronized(this) {
            server?.stop()
            server = null
            val running = scope
            scope = null
            queue.close()
            running
        }
        consumer?.join()
        s?.cancel()
        audibleUntilMs = 0L
        lock.withLock { save(builder.flush()) }
        _state.value = _state.value.copy(listening = false, currentSite = null)
    }

    private fun openServer(code: String) {
        val srv = BrowserServer(code, port, clock, { extensionVersion }) { beat -> queue.trySend(beat) }
        server = srv
        val ok = srv.start()
        _state.value = _state.value.copy(listening = ok, port = srv.boundPort ?: port, code = code)
    }

    /** One heartbeat. Public for tests. */
    suspend fun handle(beat: Heartbeat) = lock.withLock {
        if (settings.paused) return@withLock
        audibleUntilMs = if (beat.audible) clock() + gapMs else 0L
        val clean = if (settings.recordTitles) beat else beat.copy(title = null, url = null)
        save(builder.add(clean))
        checkpoint(clean.ts)
        publish(clean.ts)
    }

    /** Ends a visit when the beats have stopped coming (the browser was closed, or the person went away). */
    suspend fun watch() = lock.withLock {
        val cur = builder.peek() ?: return@withLock
        if (clock() - cur.endMs > gapMs) {
            save(builder.flush())
            publish(null)
        }
    }

    private fun publish(beatMs: Long?) {
        _state.value = _state.value.copy(currentSite = builder.peek()?.site, lastBeatMs = beatMs ?: _state.value.lastBeatMs)
    }

    private suspend fun save(visits: List<Visit>) {
        for (v in visits) {
            try {
                val open = openRow
                if (open != null && open.second == v.startMs) {
                    dao.setVisitEnd(open.first, v.endMs, v.audibleMs)
                    openRow = null
                } else {
                    dao.insertVisit(entity(v))
                }
                _state.value = _state.value.copy(saveError = null)
            } catch (e: Exception) {
                _state.value = _state.value.copy(saveError = e.message ?: e.javaClass.simpleName)
            }
        }
    }

    private suspend fun checkpoint(nowMs: Long) {
        val cur = builder.peek() ?: return
        if (nowMs - lastCheckpointMs < checkpointMs || cur.durationMs < checkpointMs) return
        try {
            val open = openRow
            if (open != null && open.second == cur.startMs) {
                dao.setVisitEnd(open.first, cur.endMs, cur.audibleMs)
            } else {
                openRow = dao.insertVisit(entity(cur)) to cur.startMs
            }
            lastCheckpointMs = nowMs
            _state.value = _state.value.copy(saveError = null)
        } catch (e: Exception) {
            _state.value = _state.value.copy(saveError = e.message ?: e.javaClass.simpleName)
        }
    }

    private fun entity(v: Visit) = SiteVisitEntity(
        startMs = v.startMs, endMs = v.endMs, site = v.site, page = v.url, title = v.title, isPrivate = v.isPrivate, audibleMs = v.audibleMs,
    )

    private companion object {
        const val WATCH_MS = 15_000L
    }
}
