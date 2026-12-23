package com.lifetracker.app.timeline

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.json.JSONArray
import org.json.JSONObject

/**
 * Something the person changed about a stretch of their day. The record itself is never touched: the change is kept beside it
 * and laid over the day when it is read, so taking the change away brings the original back (the phone's Timeline does the same).
 */
data class DayEdit(
    /** When it was made, and its name for undoing. 0 until it is added. */
    val id: Long = 0,
    val kind: Kind,
    val startMs: Long,
    val endMs: Long,
    /** For [Kind.Category]: the category's id, empty for "Not sorted". */
    val categoryId: String = "",
    /** For [Kind.Join]: what the joined period is. */
    val process: String = "",
    val site: String? = null,
) {
    enum class Kind { Category, Hide, Join }

    val name: String get() = site ?: DayView.programName(process)
}

/** The arithmetic of edits, apart from the screen and the file. */
object DayEdits {
    /** How far apart two periods of the same thing may be and still be offered for joining. */
    const val JOIN_WITHIN_MS = 60 * 60_000L

    /**
     * The day as the person wants to see it. Category changes and joins are laid on in the order they were made; what is hidden
     * is taken out last, so a later join can never bring hidden time back.
     */
    fun apply(segments: List<Segment>, edits: List<DayEdit>): List<Segment> {
        var out = segments
        for (e in edits.filter { it.kind != DayEdit.Kind.Hide }.sortedBy { it.id }) {
            out = if (e.kind == DayEdit.Kind.Category) setCategory(out, e) else join(out, e)
        }
        for (e in edits.filter { it.kind == DayEdit.Kind.Hide }) out = out.flatMap { outside(it, e.startMs, e.endMs) }
        return out
    }

    /** [edits] with [new] added, given an id later than every other. */
    fun add(edits: List<DayEdit>, new: DayEdit, nowMs: Long): List<DayEdit> =
        edits + new.copy(id = maxOf(nowMs, (edits.maxOfOrNull { it.id } ?: 0) + 1))

    fun remove(edits: List<DayEdit>, id: Long): List<DayEdit> = edits.filterNot { it.id == id }

    /** The edits that change something on the day [range]. */
    fun onDay(edits: List<DayEdit>, range: LongRange): List<DayEdit> =
        edits.filter { it.startMs <= range.last && it.endMs > range.first }.sortedBy { it.startMs }

    /** The next period of the same thing after [of] that is close enough to join it, or null. */
    fun joinable(segments: List<Segment>, of: Segment): Segment? =
        segments.firstOrNull { it.startMs >= of.endMs && it.name.equals(of.name, ignoreCase = true) && it.startMs - of.endMs <= JOIN_WITHIN_MS }

    private fun outside(s: Segment, from: Long, to: Long): List<Segment> {
        if (s.endMs <= from || s.startMs >= to) return listOf(s)
        val out = ArrayList<Segment>(2)
        if (s.startMs < from) out += s.copy(endMs = from)
        if (s.endMs > to) out += s.copy(startMs = to)
        return out
    }

    private fun setCategory(segments: List<Segment>, e: DayEdit): List<Segment> = segments.flatMap { s ->
        if (s.endMs <= e.startMs || s.startMs >= e.endMs) return@flatMap listOf(s)
        val inside = s.copy(startMs = maxOf(s.startMs, e.startMs), endMs = minOf(s.endMs, e.endMs), categoryId = e.categoryId)
        (outside(s, e.startMs, e.endMs) + inside).sortedBy { it.startMs }
    }

    /** One period in place of everything between the first and last record in the edit's range. No records there: no change. */
    private fun join(segments: List<Segment>, e: DayEdit): List<Segment> {
        val inside = segments.filter { it.endMs > e.startMs && it.startMs < e.endMs }
        if (inside.isEmpty()) return segments
        val start = maxOf(e.startMs, inside.first().startMs)
        val end = minOf(e.endMs, inside.last().endMs)
        val same = inside.firstOrNull { it.process.equals(e.process, ignoreCase = true) && it.site == e.site }
        val joined = Segment(start, end, e.process, e.site, same?.title, same?.categoryId)
        return (segments.flatMap { outside(it, start, end) } + joined).sortedBy { it.startMs }
    }
}

/** The changes, kept in `edits.json`. A missing or broken file means "no changes". */
class EditStore(private val file: File) {
    fun load(): List<DayEdit> = try {
        val array = JSONObject(file.readText()).getJSONArray("edits")
        (0 until array.length()).mapNotNull { i -> read(array.optJSONObject(i)) }
    } catch (e: Exception) {
        emptyList()
    }

    private fun read(o: JSONObject?): DayEdit? {
        if (o == null) return null
        val kind = DayEdit.Kind.entries.firstOrNull { it.name == o.optString("kind") } ?: return null
        val id = o.optLong("id", 0)
        val start = o.optLong("start", -1)
        val end = o.optLong("end", -1)
        if (id <= 0 || start < 0 || end <= start) return null
        return DayEdit(id, kind, start, end, o.optString("category", ""), o.optString("process", ""), o.optString("site", "").ifEmpty { null })
    }

    /** Written beside the old file and then moved over it, so a crash cannot leave half a file. Returns false if it could not. */
    fun save(edits: List<DayEdit>): Boolean = try {
        file.absoluteFile.parentFile?.mkdirs()
        val array = JSONArray()
        for (e in edits) {
            array.put(
                JSONObject().put("id", e.id).put("kind", e.kind.name).put("start", e.startMs).put("end", e.endMs)
                    .put("category", e.categoryId).put("process", e.process).put("site", e.site ?: ""),
            )
        }
        val temp = File(file.absolutePath + ".tmp")
        temp.writeText(JSONObject().put("edits", array).toString(2))
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        true
    } catch (e: Exception) {
        false
    }
}
