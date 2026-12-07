package com.lifetracker.app.data

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** How the assistant's searches name the things on an entry: its category, that category's parent, and its accounts. */
class MoneyNames(val category: (String) -> String, val parent: (String) -> String, val account: (String) -> String?)

/**
 * Which money entries the assistant means, in the app's own terms: used by the search ("entries" lookup) and by the bulk actions,
 * so both find exactly the same entries. Every field is optional; empty means "any". Pure, so it can be tested.
 */
data class EntryFilter(
    val from: String = "",
    val to: String = "",
    /** Words that must all appear in the name, note, category, person or tags (or one of them is the amount). */
    val query: String = "",
    /** A name, or "any" for entries that name somebody. */
    val person: String = "",
    val notPerson: List<String> = emptyList(),
    /** "income", "expense" or "transfer". */
    val kind: String = "",
    val category: String = "",
    val tag: String = "",
    val account: String = "",
    val min: Double? = null,
    val max: Double? = null,
) {
    /** False for a filter that would match every entry: bulk actions refuse those. */
    val constrained: Boolean
        get() = from.isNotEmpty() || to.isNotEmpty() || query.isNotBlank() || person.isNotEmpty() || notPerson.isNotEmpty() || kindInt() != null ||
            category.isNotEmpty() || tag.isNotEmpty() || account.isNotEmpty() || min != null || max != null

    fun kindInt(): Int? = when (kind.trim().lowercase(Locale.ROOT)) {
        "income" -> KIND_INCOME
        "expense" -> KIND_EXPENSE
        "transfer" -> KIND_TRANSFER
        else -> null
    }

    private fun fold(s: String) = TrackerMigration.fold(s)

    private fun isAny(p: String) = fold(p) in setOf("any", "anyone", "everyone", "all", "*", "people")

    private fun personHit(entryPerson: String, wanted: String): Boolean {
        val e = fold(entryPerson)
        val w = fold(wanted)
        return e.isNotEmpty() && w.isNotEmpty() && (e == w || e.contains(w))
    }

    fun matches(e: MoneyEntryEntity, n: MoneyNames): Boolean {
        if (from.isNotEmpty() && e.date < from) return false
        if (to.isNotEmpty() && e.date > to) return false
        kindInt()?.let { if (e.kind != it) return false }
        if (min != null && e.amount < min) return false
        if (max != null && e.amount > max) return false
        if (person.isNotEmpty()) {
            if (isAny(person)) {
                if (e.person.isBlank()) return false
            } else if (!personHit(e.person, person)) return false
        }
        if (notPerson.any { personHit(e.person, it) }) return false
        if (category.isNotEmpty()) {
            val c = fold(category)
            if (fold(n.category(e.categoryId)) != c && fold(n.parent(e.categoryId)) != c) return false
        }
        if (tag.isNotEmpty()) {
            val t = fold(tag.removePrefix("#"))
            if (MoneyTags.split(e.tags).none { fold(it) == t }) return false
        }
        if (account.isNotEmpty()) {
            val a = fold(account)
            if (listOfNotNull(n.account(e.accountId), n.account(e.toAccountId)).none { fold(it).contains(a) }) return false
        }
        if (query.isNotBlank()) {
            val hay = fold(listOf(e.name, e.note, n.category(e.categoryId), e.person, e.tags.replace(",", " ")).joinToString(" "))
            val amount = agentNum(e.amount)
            if (!fold(query).split(' ').all { w -> hay.contains(w) || amount == w }) return false
        }
        return true
    }

    /** The filter in words, for a card or a report heading: "income · from anyone except nanu · category Pocket money". */
    fun describe(): String {
        val parts = ArrayList<String>()
        kindInt()?.let { parts += kind.trim().lowercase(Locale.ROOT) }
        if (person.isNotEmpty()) parts += if (isAny(person)) "from anyone" else "person $person"
        if (notPerson.isNotEmpty()) parts += "except " + notPerson.joinToString(", ")
        if (category.isNotEmpty()) parts += "category $category"
        if (tag.isNotEmpty()) parts += "tag ${tag.removePrefix("#")}"
        if (account.isNotEmpty()) parts += "account $account"
        if (query.isNotBlank()) parts += "\"${query.trim()}\""
        if (min != null) parts += "from ${agentNum(min)}"
        if (max != null) parts += "up to ${agentNum(max)}"
        if (from.isNotEmpty() || to.isNotEmpty()) parts += (from.ifEmpty { "start" }) + " to " + (to.ifEmpty { "today" })
        return parts.ifEmpty { listOf("all entries") }.joinToString(" · ")
    }

    fun toJson(): JSONObject {
        val o = JSONObject()
        if (from.isNotEmpty()) o.put("from", from)
        if (to.isNotEmpty()) o.put("to", to)
        if (query.isNotBlank()) o.put("query", query)
        if (person.isNotEmpty()) o.put("person", person)
        if (notPerson.isNotEmpty()) o.put("not_person", JSONArray(notPerson))
        if (kind.isNotEmpty()) o.put("kind", kind)
        if (category.isNotEmpty()) o.put("category", category)
        if (tag.isNotEmpty()) o.put("tag", tag)
        if (account.isNotEmpty()) o.put("account", account)
        min?.let { o.put("min", it) }
        max?.let { o.put("max", it) }
        return o
    }

    companion object {
        fun fromJson(o: JSONObject?): EntryFilter {
            if (o == null) return EntryFilter()
            return EntryFilter(
                from = o.text("from"), to = o.text("to"), query = o.text("query"), person = o.text("person"), notPerson = o.list("not_person"),
                kind = o.text("kind"), category = o.text("category"), tag = o.text("tag"), account = o.text("account"),
                min = o.number("min"), max = o.number("max"),
            )
        }

        /** "2 Dec", or "2 Dec 2025" when it is not this year. */
        fun shortDate(date: String, today: LocalDate = LocalDate.now()): String {
            val d = runCatching { LocalDate.parse(date) }.getOrNull() ?: return date
            return d.format(DateTimeFormatter.ofPattern(if (d.year == today.year) "d MMM" else "d MMM yyyy", Locale.ENGLISH))
        }
    }
}
