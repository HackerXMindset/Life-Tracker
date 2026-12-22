package com.lifetracker.app.tracking

/** What the computer looked like at one moment. */
class Reading(
    /** The program in front, such as `Code.exe`. Null when there is no window in front. */
    val process: String?,
    /** The title bar text of that window. */
    val title: String?,
    /** How long since the last key press or mouse move. */
    val idleMs: Long,
    /** The screen is locked (or the sign-in screen is showing). */
    val locked: Boolean,
    /** A video (or other sound) is playing in the browser in front, so no key presses does not mean nobody is there. */
    val watching: Boolean = false,
)

/** A stretch of time in one program. */
data class Block(val startMs: Long, val endMs: Long, val process: String, val title: String?) {
    val durationMs: Long get() = endMs - startMs
}

/** Something that can look at the computer. The real one talks to Windows; tests use a fake. */
interface WindowReader {
    fun read(): Reading
}

/** Program names to leave out of the record, such as a password manager. Matches without caring about case or `.exe`. */
class IgnoreList(names: Collection<String>) {
    private val set = names.map { normalize(it) }.filter { it.isNotEmpty() }.toSet()

    fun matches(process: String?): Boolean = process != null && normalize(process) in set

    val isEmpty: Boolean get() = set.isEmpty()

    companion object {
        fun normalize(name: String): String = name.trim().lowercase().removeSuffix(".exe")
    }
}
