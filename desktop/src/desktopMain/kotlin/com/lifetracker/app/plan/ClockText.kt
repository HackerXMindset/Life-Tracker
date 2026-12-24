package com.lifetracker.app.plan

/** Times of day as typed and shown: minutes after midnight, 0..1439. */
object ClockText {
    private val TYPED = Regex("""^(\d{1,2})(?:[:.]?(\d{2}))?\s*([ap]\.?m\.?)?$""", RegexOption.IGNORE_CASE)

    /** "9", "9:30", "0930", "21.15", "9 pm". Null when it is not a time. */
    fun parse(text: String): Int? {
        val m = TYPED.matchEntire(text.trim()) ?: return null
        var hour = m.groupValues[1].toInt()
        val minute = m.groupValues[2].ifEmpty { "0" }.toInt()
        val half = m.groupValues[3].lowercase().take(1)
        if (half.isNotEmpty()) {
            if (hour !in 1..12) return null
            hour = hour % 12 + if (half == "p") 12 else 0
        }
        return if (hour in 0..23 && minute in 0..59) hour * 60 + minute else null
    }

    fun format(minute: Int): String = "%02d:%02d".format(minute / 60, minute % 60)
}
