package com.lifetracker.app.data

/** Turns the few marks the assistant uses in a reply (**bold**, "- " lists) into plain pieces the chat bubble can draw. */
object AgentFormat {
    /** One run of text; [bold] when it was between ** marks. */
    data class Span(val text: String, val bold: Boolean)

    /** A list line starts with "- ", "* " or "• " (after spaces) and is shown with a dot. */
    private val BULLET = Regex("^(\\s*)[-*•]\\s+")

    /** The reply split into runs of normal and bold text. Marks that never close are left as typed; a lone * is never taken for bold. */
    fun spans(reply: String): List<Span> {
        val text = reply.replace("\r\n", "\n").lines().joinToString("\n") { BULLET.replace(it) { m -> m.groupValues[1] + "• " } }.trim()
        val out = ArrayList<Span>()
        var i = 0
        while (i < text.length) {
            val open = text.indexOf("**", i)
            if (open < 0) break
            val close = text.indexOf("**", open + 2)
            if (close < 0) break
            val inner = text.substring(open + 2, close)
            if (inner.isEmpty() || inner.contains('\n')) {
                // not a real pair: keep the marks as text and go on after them
                out += Span(text.substring(i, open + 2), false)
                i = open + 2
                continue
            }
            if (open > i) out += Span(text.substring(i, open), false)
            out += Span(inner, true)
            i = close + 2
        }
        if (i < text.length) out += Span(text.substring(i), false)
        return out.fold(ArrayList<Span>()) { acc, s ->
            if (acc.isNotEmpty() && acc.last().bold == s.bold) acc[acc.lastIndex] = Span(acc.last().text + s.text, s.bold) else acc += s
            acc
        }
    }

    /** The reply as plain text, for a notification: no ** marks. */
    fun plain(reply: String): String = spans(reply).joinToString("") { it.text }
}
