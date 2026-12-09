package com.lifetracker.app.data

import android.content.Context
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

/** One thing that can be found: a money entry, meal, Timeline entry, habit, place or message of a past chat. */
data class SearchDoc(
    val type: String,
    /** What the assistant may use to act on it (a ref like "#ab12cd", or ""). */
    val ref: String,
    val date: String,
    /** The main words (a name): they count three times as much as [text]. */
    val title: String,
    val text: String,
    /** The one line shown for a hit. */
    val line: String,
)

/**
 * A ranked search over everything in the app, in the manner of the memory search of other assistants: every word must match (a word may be
 * an exact match, the start of a word, or a close spelling), names count more than notes, newer things count a little more. Words can be
 * joined with OR, left out with -word, and "exact phrases" must appear as written. Pure, so it can be tested.
 */
object AgentSearch {
    const val LIMIT = 25
    private const val HALF_LIFE_DAYS = 180.0

    class Query(val groups: List<List<String>>, val not: List<String>, val phrases: List<String>) {
        val isEmpty: Boolean get() = groups.isEmpty() && phrases.isEmpty()
    }

    fun words(text: String): List<String> =
        text.lowercase(Locale.ROOT).split(Regex("""[^\p{L}\p{N}]+""")).filter { it.isNotEmpty() }

    /** "rahul OR priya biryani -tea \"night out\"" as groups of alternatives that must each match, words to leave out and phrases. */
    fun parse(text: String): Query {
        val phrases = ArrayList<String>()
        val rest = Regex(""""([^"]+)"""").replace(text) { m ->
            words(m.groupValues[1]).joinToString(" ").takeIf { it.isNotEmpty() }?.let { phrases += it }
            " "
        }
        val groups = ArrayList<MutableList<String>>()
        val not = ArrayList<String>()
        var joinNext = false
        for (raw in rest.split(Regex("""\s+""")).filter { it.isNotEmpty() }) {
            if (raw == "OR") {
                joinNext = groups.isNotEmpty()
                continue
            }
            if (raw.length > 1 && raw.startsWith("-")) {
                not += words(raw.substring(1))
                continue
            }
            val ws = words(raw)
            if (ws.isEmpty()) continue
            if (joinNext) groups.last().addAll(ws) else ws.forEach { groups.add(mutableListOf(it)) }
            joinNext = false
        }
        return Query(groups, not, phrases)
    }

    private fun allowedEdits(len: Int) = if (len >= 8) 2 else 1

    /** The edit distance of two words when it is at most [max], else max + 1. */
    fun distance(a: String, b: String, max: Int): Int {
        if (kotlin.math.abs(a.length - b.length) > max) return max + 1
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            var best = cur[0]
            for (j in 1..b.length) {
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                if (cur[j] < best) best = cur[j]
            }
            if (best > max) return max + 1
            prev = cur
        }
        return prev[b.length]
    }

    /** How well one searched word matches one word of a document: 1 exact, 0.7 start of the word, 0.5 close spelling, 0 none. */
    fun termMatch(term: String, token: String): Double = when {
        token == term -> 1.0
        term.length >= 3 && token.startsWith(term) -> 0.7
        term.length >= 5 && token.length >= 4 && distance(term, token, allowedEdits(term.length)) <= allowedEdits(term.length) -> 0.5
        else -> 0.0
    }

    private fun best(term: String, tokens: List<String>): Double = tokens.maxOfOrNull { termMatch(term, it) } ?: 0.0

    /** The score of a document for a query, or 0 when it does not match (a word or phrase is missing, or a left-out word is there). */
    fun score(doc: SearchDoc, q: Query, today: LocalDate): Double {
        if (q.isEmpty) return 0.0
        val title = words(doc.title)
        val text = words(doc.text)
        val all = title + text
        if (q.not.any { n -> all.any { termMatch(n, it) >= 0.7 } }) return 0.0
        var total = 0.0
        for (group in q.groups) {
            val s = group.maxOf { term -> maxOf(best(term, title) * 3.0, best(term, text)) }
            if (s <= 0.0) return 0.0
            total += s
        }
        if (q.phrases.isNotEmpty()) {
            val hay = all.joinToString(" ")
            for (p in q.phrases) {
                if (!hay.contains(p)) return 0.0
                total += 2.0
            }
        }
        val age = runCatching { ChronoUnit.DAYS.between(LocalDate.parse(doc.date), today) }.getOrNull()?.coerceAtLeast(0)
        val recency = if (age == null) 1.0 else 0.5 + 0.5 * Math.pow(0.5, age / HALF_LIFE_DAYS)
        return total * recency
    }

    class Hit(val doc: SearchDoc, val score: Double)

    fun search(docs: List<SearchDoc>, q: Query, today: LocalDate): List<Hit> =
        docs.mapNotNull { d -> score(d, q, today).takeIf { it > 0.0 }?.let { Hit(d, it) } }
            .sortedWith(compareByDescending<Hit> { it.score }.thenByDescending { it.doc.date })

    /** A short piece of a long text around the first word that matched. */
    fun snippet(text: String, q: Query, width: Int = 140): String {
        val flat = text.replace(Regex("""\s+"""), " ").trim()
        if (flat.length <= width) return flat
        val low = flat.lowercase(Locale.ROOT)
        val at = (q.groups.flatten() + q.phrases).mapNotNull { low.indexOf(it).takeIf { i -> i >= 0 } }.minOrNull() ?: 0
        val start = (at - width / 4).coerceAtLeast(0)
        val end = (start + width).coerceAtMost(flat.length)
        return (if (start > 0) "…" else "") + flat.substring(start, end).trim() + if (end < flat.length) "…" else ""
    }

    fun report(query: String, hits: List<Hit>): String {
        if (hits.isEmpty()) return "FIND \"$query\": no matches. (Close spellings and word beginnings are matched. Try fewer or shorter words, or OR between alternatives.)"
        val shown = hits.take(LIMIT)
        val out = StringBuilder("FIND \"$query\": ${hits.size} match${if (hits.size == 1) "" else "es"}, best first${if (hits.size > shown.size) " (top ${shown.size})" else ""}:\n")
        shown.forEach { out.append("- [${it.doc.type}] ${it.doc.line}\n") }
        return out.toString().trimEnd()
    }
}

/** Gathers what can be found, from the areas the assistant may see, and runs the search. */
object AgentFindData {
    private fun num(n: Double): String = AgentAnalysis.fmt(n)

    suspend fun docs(context: Context, from: String, to: String): List<SearchDoc> {
        val db = AppDatabase.get(context)
        val out = ArrayList<SearchDoc>()
        fun inRange(date: String) = date >= from && date <= to
        if (AgentVisibility.isOn(context, AgentArea.MONEY)) {
            val dao = db.moneyDao()
            val cats = dao.allCategories().associateBy { it.id }
            fun cat(id: String) = cats[id]?.name.orEmpty()
            val main = { id: String -> cats[id]?.parentId?.takeIf { it.isNotEmpty() }?.let { cats[it]?.name }.orEmpty() }
            val ledger = MoneySettings(context).currentLedger
            dao.allEntries().filter { it.ledgerId == ledger && inRange(it.date) }.forEach { e ->
                val kind = when (e.kind) { KIND_INCOME -> "income"; KIND_TRANSFER -> "transfer"; else -> "expense" }
                val line = "#${AgentRules.shortRef(e.id)} ${e.date} $kind ${num(e.amount)} ${e.name}" + (if (e.kind != KIND_TRANSFER) " [${cat(e.categoryId)}]" else "") +
                    (if (e.person.isNotBlank()) " person:${e.person}" else "") + (if (e.note.isNotBlank()) " note:${e.note.take(60)}" else "")
                out += SearchDoc("money", "#" + AgentRules.shortRef(e.id), e.date, e.name, listOf(e.note, cat(e.categoryId), main(e.categoryId), e.person, e.tags, kind, num(e.amount)).joinToString(" "), line)
            }
        }
        if (AgentVisibility.isOn(context, AgentArea.FOOD)) {
            db.foodDao().mealsBetweenOnce(from, to).forEach { m ->
                out += SearchDoc("meal", "#" + AgentRules.shortRef(m.id), m.date, m.name, m.mealType, "#${AgentRules.shortRef(m.id)} ${m.date} ${AgentFood.clock(m.minuteOfDay)} ${m.mealType} ${m.name}")
            }
        }
        if (AgentVisibility.isOn(context, AgentArea.TIMELINE)) {
            val types = db.activityDao().all().associateBy { it.id }
            db.entryDao().between(from, to).forEach { e ->
                val activity = types[e.category]?.name ?: e.category
                val span = AgentFood.clock(e.startMinute) + (e.endMinute?.let { "-" + AgentFood.clock(it) } ?: "")
                out += SearchDoc("timeline", "#t${e.id}", e.date, e.title, e.note + " " + activity, "#t${e.id} ${e.date} $span $activity: ${e.title}" + if (e.note.isNotBlank()) " note:${e.note.take(60)}" else "")
            }
        }
        if (AgentVisibility.isOn(context, AgentArea.HABITS)) {
            db.habitDao().allHabits().filter { it.deletedAt == 0L }.forEach { h -> out += SearchDoc("habit", "", "", h.name, h.unitLabel, "habit ${h.name}" + if (h.archived) " (archived)" else "") }
        }
        if (AgentVisibility.isOn(context, AgentArea.PLACES)) {
            db.placeDao().allPlaces().filter { it.deletedMs == 0L }.forEach { p -> out += SearchDoc("place", "", "", p.name, "", "place ${p.name}") }
        }
        // Past chats: what you and the assistant said, so "what did we decide about..." can be answered.
        AgentHistory.chats(context).forEach { chat ->
            AgentHistory.load(context, chat.id).filter { it.text.isNotBlank() && !it.error }.forEach { m ->
                val date = java.time.Instant.ofEpochMilli(m.time).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()
                if (!inRange(date)) return@forEach
                out += SearchDoc("chat", "", date, "", m.text, "$date ${if (m.fromUser) "you" else "assistant"} in \"${chat.title.take(40)}\": " + m.text.replace(Regex("""\s+"""), " ").take(140))
            }
        }
        return out
    }

    suspend fun report(context: Context, l: AgentLookup): String {
        val q = AgentSearch.parse(l.query)
        if (q.isEmpty) return "FIND: the search needs at least one word."
        val hits = AgentSearch.search(docs(context, l.from, l.to), q, LocalDate.now())
        return AgentSearch.report(l.query, hits)
    }
}
