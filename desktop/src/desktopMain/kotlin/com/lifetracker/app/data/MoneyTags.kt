package com.lifetracker.app.data

/** Helpers for the comma-joined tags on a money entry, and the colours a tag can have. */
object MoneyTags {
    /** BeeCount's twenty tag colours. */
    val PALETTE: List<Long> = listOf(
        0xFFFF5722, 0xFFE91E63, 0xFF9C27B0, 0xFF673AB7, 0xFF3F51B5, 0xFF2196F3, 0xFF03A9F4, 0xFF00BCD4, 0xFF009688, 0xFF4CAF50,
        0xFF8BC34A, 0xFFCDDC39, 0xFFFFC107, 0xFFFF9800, 0xFF795548, 0xFF607D8B, 0xFFF44336, 0xFF00E676, 0xFFFF4081, 0xFF536DFE,
    )

    const val MAX_NAME = 20

    fun colorAt(index: Int): Long = PALETTE[Math.floorMod(index, PALETTE.size)]

    fun split(tags: String): List<String> =
        tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }

    fun join(tags: List<String>): String = tags.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.joinToString(",")

    /** How many entries carry each tag. */
    fun counts(entries: List<MoneyEntryEntity>): Map<String, Int> {
        val out = HashMap<String, Int>()
        entries.forEach { e -> split(e.tags).forEach { out[it] = (out[it] ?: 0) + 1 } }
        return out
    }

    /** [tags] with [old] called [new]; if [new] is already there the two merge. */
    fun rename(tags: String, old: String, new: String): String =
        join(split(tags).map { if (it.equals(old, ignoreCase = true)) new else it })

    fun remove(tags: String, name: String): String =
        join(split(tags).filterNot { it.equals(name, ignoreCase = true) })

    /** Whether [name] is a usable tag name next to [others] (not blank, not too long, not a repeat ignoring case or commas). */
    fun problem(name: String, others: Collection<String>): String? {
        val n = name.trim()
        return when {
            n.isEmpty() -> "Tag name is required"
            n.length > MAX_NAME -> "Tag name is too long"
            n.contains(',') -> "A tag name cannot contain a comma"
            others.any { it.equals(n, ignoreCase = true) } -> "Tag name already exists"
            else -> null
        }
    }
}
