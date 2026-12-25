package com.lifetracker.app.focus

import com.lifetracker.app.data.FocusSessionData
import com.lifetracker.app.data.FocusTimer
import com.lifetracker.app.data.PhaseEnd
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The running focus timer on the PC. The rules are the phone's ([FocusTimer], copied unchanged); this adds keeping the state on
 * disk and remembering when the timer ran. It blocks nothing: afterwards it can say what was in front meanwhile.
 */
class FocusDesk(
    private val store: FocusStore,
    private val clock: () -> Long = System::currentTimeMillis,
    /** A session that has just been kept, for what it does to its habit. Must not block. */
    private val onKept: (FocusSessionData) -> Unit = {},
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    data class State(
        val running: Running? = null,
        /** Newest first. */
        val kept: List<Kept> = emptyList(),
        val nowMs: Long = 0,
        val message: String? = null,
        val saveFailed: Boolean = false,
    )

    private val _state = MutableStateFlow(State(store.loadRunning(), store.loadKept(), clock()))
    val state: StateFlow<State> = _state

    @Synchronized
    fun start(label: String, minutes: Int, breakMinutes: Int, habitId: String = "") {
        if (_state.value.running != null) return
        val now = clock()
        set(Running(FocusTimer.start(habitId, label, minutes, breakMinutes, 0, false, now)), now)
    }

    @Synchronized
    fun pause() = change { r, now -> Running(FocusTimer.pause(r.state, now), r.spans(now)) }

    @Synchronized
    fun resume() = change { r, now -> Running(FocusTimer.resume(r.state, now), r.done) }

    @Synchronized
    fun addMinute() = change { r, now ->
        val next = FocusTimer.addMinute(r.state, now)
        // A countdown that had just reached its target starts a new stretch from now.
        if (next.sinceMillis != r.state.sinceMillis) Running(next, r.spans(now)) else Running(next, r.done)
    }

    /** Skip the break, continue after it, or end a focus round early and take the break. */
    @Synchronized
    fun advance() {
        val running = _state.value.running ?: return
        val now = clock()
        val result = FocusTimer.advance(running.state, now, newId)
        if (result.state == running.state) return
        result.saved?.let { keep(it, running.spans(now)) }
        set(Running(result.state), now)
    }

    /** Stop the timer. Under 30 seconds there is nothing to keep, as on the phone. */
    @Synchronized
    fun end() {
        val running = _state.value.running ?: return
        val now = clock()
        val saved = FocusTimer.stop(running.state, now, FocusTimer.metGoal(running.state, now), newId)
        saved?.let { keep(it, running.spans(now)) }
        set(null, now, if (saved == null && !running.state.isBreak) "Under 30 seconds, so it was not kept." else null)
    }

    /** Call about once a second. Ends a phase that is due and says which alert to give. */
    @Synchronized
    fun tick(): PhaseEnd.Alert {
        val running = _state.value.running
        val now = clock()
        if (running == null) return PhaseEnd.Alert.None
        val end = FocusTimer.phaseEndMillis(running.state)
        if (end == null || now < end) {
            _state.value = _state.value.copy(nowMs = now)
            return PhaseEnd.Alert.None
        }
        val result = FocusTimer.onPhaseEnd(running.state, now, newId)
        result.saved?.let { keep(it, running.spans(end)) }
        set(if (result.state.finished) null else Running(result.state), now)
        return result.alert
    }

    /** Forgets the sessions that began in [range], for "Delete records". Returns how many. */
    @Synchronized
    fun erase(range: LongRange): Int {
        val before = _state.value.kept
        val left = before.filterNot { it.session.startedAtMillis in range }
        if (left.size == before.size) return 0
        val ok = store.saveKept(left)
        _state.value = _state.value.copy(kept = left, saveFailed = !ok)
        return before.size - left.size
    }

    private fun change(next: (Running, Long) -> Running) {
        val running = _state.value.running ?: return
        val now = clock()
        set(next(running, now), now)
    }

    private fun keep(session: FocusSessionData, spans: List<Span>) {
        val kept = listOf(Kept(session, spans)) + _state.value.kept
        val ok = store.saveKept(kept)
        _state.value = _state.value.copy(kept = kept, saveFailed = !ok)
        onKept(session)
    }

    private fun set(running: Running?, now: Long, message: String? = null) {
        val ok = store.saveRunning(running)
        _state.value = _state.value.copy(running = running, nowMs = now, message = message, saveFailed = _state.value.saveFailed || !ok)
    }
}
