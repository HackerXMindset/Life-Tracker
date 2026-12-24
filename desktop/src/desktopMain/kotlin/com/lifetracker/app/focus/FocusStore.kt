package com.lifetracker.app.focus

import com.lifetracker.app.data.FocusSessionData
import com.lifetracker.app.data.FocusState
import com.lifetracker.app.data.FocusTimer
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.json.JSONArray
import org.json.JSONObject

/** A stretch during which the timer was running. Pauses are the gaps between them. */
data class Span(val startMs: Long, val endMs: Long)

/** A finished session, with when its timer actually ran, so what happened meanwhile can be looked up. */
data class Kept(val session: FocusSessionData, val spans: List<Span>)

/** The timer as it stands. [done] holds the earlier running stretches of this phase. */
data class Running(val state: FocusState, val done: List<Span> = emptyList()) {
    /** When the timer ran in this phase, up to [at] and never past the end of a countdown. */
    fun spans(at: Long): List<Span> {
        val since = state.sinceMillis ?: return done
        val end = minOf(at, FocusTimer.phaseEndMillis(state) ?: at)
        return if (end > since) done + Span(since, end) else done
    }
}

/** The running timer in `focus.json` and finished sessions in `focus_sessions.json`, both in the app's data folder. */
class FocusStore(dir: File) {
    private val runningFile = File(dir, "focus.json")
    private val keptFile = File(dir, "focus_sessions.json")

    fun loadRunning(): Running? = try {
        val json = JSONObject(runningFile.readText())
        FocusTimer.fromJson(json.getString("state"))?.let { Running(it, spans(json.optJSONArray("done"))) }
    } catch (e: Exception) {
        null
    }

    fun saveRunning(running: Running?): Boolean = try {
        if (running == null) {
            !runningFile.exists() || runningFile.delete()
        } else {
            write(runningFile, JSONObject().put("state", FocusTimer.toJson(running.state)).put("done", array(running.done)).toString())
        }
    } catch (e: Exception) {
        false
    }

    /** Newest first. */
    fun loadKept(): List<Kept> {
        if (!keptFile.exists()) return emptyList()
        return try {
            val all = JSONObject(keptFile.readText()).getJSONArray("sessions")
            (0 until all.length()).mapNotNull { read(all.optJSONObject(it)) }.sortedByDescending { it.session.startedAtMillis }
        } catch (e: Exception) {
            // Set the unreadable file aside, so the next save does not write over the history in it.
            runCatching { Files.move(keptFile.toPath(), File(keptFile.path + ".bad").toPath(), StandardCopyOption.REPLACE_EXISTING) }
            emptyList()
        }
    }

    fun saveKept(kept: List<Kept>): Boolean = try {
        val all = JSONArray()
        for (k in kept) {
            val s = k.session
            all.put(
                JSONObject().put("id", s.id).put("habitId", s.habitId).put("target", s.targetMinutes).put("seconds", s.seconds)
                    .put("completed", s.completed).put("started", s.startedAtMillis).put("label", s.label).put("spans", array(k.spans)),
            )
        }
        write(keptFile, JSONObject().put("sessions", all).toString(2))
    } catch (e: Exception) {
        false
    }

    private fun read(o: JSONObject?): Kept? {
        if (o == null) return null
        val id = o.optString("id")
        val seconds = o.optInt("seconds")
        val started = o.optLong("started")
        if (id.isEmpty() || seconds <= 0 || started <= 0) return null
        val session = FocusSessionData(id, o.optString("habitId"), o.optInt("target"), seconds, o.optBoolean("completed"), started, o.optString("label"))
        return Kept(session, spans(o.optJSONArray("spans")))
    }

    private fun array(spans: List<Span>) = JSONArray().also { a -> spans.forEach { a.put(JSONArray().put(it.startMs).put(it.endMs)) } }

    private fun spans(a: JSONArray?): List<Span> = if (a == null) emptyList() else (0 until a.length()).mapNotNull { i ->
        val pair = a.optJSONArray(i) ?: return@mapNotNull null
        Span(pair.optLong(0), pair.optLong(1)).takeIf { it.startMs > 0 && it.endMs > it.startMs }
    }

    /** Written beside the old file and then moved over it, so a crash cannot leave half a file. */
    private fun write(file: File, text: String): Boolean {
        file.absoluteFile.parentFile?.mkdirs()
        val temp = File(file.absolutePath + ".tmp")
        temp.writeText(text)
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        return true
    }
}
