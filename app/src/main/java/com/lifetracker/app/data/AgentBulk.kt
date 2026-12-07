package com.lifetracker.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Changing or deleting many money entries with one confirm card. The assistant only says which entries (a filter) and what to set;
 * the app finds them, and the card is written here from what was found (how many, what they add up to, a few examples), never from the
 * assistant's own words. The ids found are kept on the action, so what you confirm is exactly what runs.
 */
object AgentBulk {
    const val MAX = 500

    private fun num(n: Double) = agentNum(n)

    private fun fold(s: String) = TrackerMigration.fold(s)

    /** What a bulk edit sets. A null field means "leave it". */
    class Changes(
        val categoryId: String?, val categoryKind: Int?, val categoryName: String,
        val person: String?, val accountId: String?, val accountName: String,
        val tagsAdd: List<String>, val tagsRemove: List<String>, val exclude: Boolean?, val note: String?,
    ) {
        val any: Boolean get() = categoryId != null || person != null || accountId != null || tagsAdd.isNotEmpty() || tagsRemove.isNotEmpty() || exclude != null || note != null

        fun describe(): String {
            val parts = ArrayList<String>()
            if (categoryId != null) parts += "category to $categoryName"
            if (person != null) parts += if (person.isEmpty()) "no person" else "person to $person"
            if (accountId != null) parts += if (accountId.isEmpty()) "no account" else "account to $accountName"
            if (tagsAdd.isNotEmpty()) parts += "add tag " + tagsAdd.joinToString(", ")
            if (tagsRemove.isNotEmpty()) parts += "remove tag " + tagsRemove.joinToString(", ")
            if (exclude != null) parts += if (exclude) "leave out of budget" else "count in budget"
            if (note != null) parts += if (note.isEmpty()) "clear note" else "note to \"$note\""
            return parts.joinToString(", ")
        }

        /** The entry as it would be after the change (the same entry when nothing applies to it). */
        fun apply(e: MoneyEntryEntity): MoneyEntryEntity {
            var x = e
            if (categoryId != null && e.kind == categoryKind) x = x.copy(categoryId = categoryId)
            if (person != null && e.kind != KIND_TRANSFER && !(e.kind == KIND_EXPENSE && e.source != SOURCE_MINE)) x = x.copy(person = person)
            if (accountId != null) x = x.copy(accountId = accountId)
            if (tagsAdd.isNotEmpty() || tagsRemove.isNotEmpty()) {
                val gone = tagsRemove.map { fold(it) }.toSet()
                val kept = MoneyTags.split(x.tags).filter { fold(it) !in gone }
                x = x.copy(tags = MoneyTags.join(kept + tagsAdd))
            }
            if (exclude != null && e.kind == KIND_EXPENSE) x = x.copy(excludeFromBudget = exclude)
            if (note != null) x = x.copy(note = note)
            return x
        }
    }

    private fun namesOf(cats: List<MoneyCategoryEntity>, accounts: List<MoneyAccountEntity>): MoneyNames {
        val byId = cats.associateBy { it.id }
        val acc = accounts.associate { it.id to it.name }
        return MoneyNames(
            category = { byId[it]?.name ?: "?" },
            parent = { id -> byId[id]?.parentId?.let { byId[it]?.name }.orEmpty() },
            account = { acc[it] },
        )
    }

    private suspend fun resolve(dao: MoneyDao, filter: EntryFilter, set: JSONObject): Changes {
        var categoryId: String? = null
        var categoryKind: Int? = null
        var categoryName = ""
        if (set.text("category").isNotEmpty()) {
            val kinds = filter.kindInt()?.let { listOf(it) } ?: listOf(KIND_EXPENSE, KIND_INCOME)
            val pool = dao.allCategories().filter { !it.archived }
            val c = kinds.firstNotNullOfOrNull { k -> AgentRules.match(pool.filter { it.kind == k }, set.text("category")) { it.name } }
                ?: throw AgentException("There is no category called \"${set.text("category")}\".")
            categoryId = c.id
            categoryKind = c.kind
            categoryName = c.name
        }
        var accountId: String? = null
        var accountName = ""
        if (set.has("account")) {
            val n = set.text("account")
            if (n.isEmpty()) accountId = "" else {
                val acc = AgentRules.match(dao.allAccounts().filter { !it.archived }, n) { it.name } ?: throw AgentException("There is no account called \"$n\".")
                accountId = acc.id
                accountName = acc.name
            }
        }
        return Changes(
            categoryId, categoryKind, categoryName, if (set.has("person")) set.text("person") else null, accountId, accountName,
            set.list("tags_add").map { it.removePrefix("#") }, set.list("tags_remove").map { it.removePrefix("#") }, set.flag("exclude_from_budget"),
            if (set.has("note")) set.text("note") else null,
        )
    }

    private fun examples(rows: List<MoneyEntryEntity>): String =
        rows.take(3).joinToString("; ") { e ->
            EntryFilter.shortDate(e.date) + " " + e.name + " " + num(e.amount) + if (e.person.isNotBlank()) " (${e.person})" else ""
        }

    /**
     * Turns the assistant's bulk action into a checked card: finds the entries, rewrites the summary from them and keeps their ids.
     * Returns the action failed (with the reason) when nothing matches, the filter is empty or it is too much.
     */
    suspend fun prepare(context: Context, action: AgentAction): AgentAction {
        fun fail(why: String) = action.copy(status = AgentAction.FAILED, result = why)
        try {
            val a = action.args
            val filter = EntryFilter.fromJson(a.optJSONObject("filter"))
            if (!filter.constrained) return fail("It did not say which entries. Name a person, category, tag, amount, words or dates.")
            val dao = AppDatabase.get(context).moneyDao()
            val book = MoneySettings(context).currentLedger
            val names = namesOf(dao.allCategories(), dao.allAccounts())
            val found = dao.allEntries().filter { it.ledgerId == book && filter.matches(it, names) }
            if (found.isEmpty()) return fail("No entries match (${filter.describe()}) in the open money book.")
            val delete = action.tool == "money_bulk_delete"
            val changes = if (delete) null else resolve(dao, filter, a.optJSONObject("set") ?: JSONObject()).also {
                if (!it.any) return fail("It did not say what to change.")
            }
            val hit = if (changes == null) found else found.filter { changes.apply(it) != it }
            if (hit.isEmpty()) return fail("All ${found.size} matching entries already look like that, so nothing would change.")
            if (hit.size > MAX) return fail("That is ${hit.size} entries; the most I change at once is $MAX. Narrow it with dates or another filter.")
            val total = hit.sumOf { it.amount }
            val skipped = found.size - hit.size
            val summary = (if (delete) "Delete ${hit.size} entries" else "Change ${changes!!.describe()} on ${hit.size} entries") +
                " (${filter.describe()}; together ${num(total)}). E.g. ${examples(hit)}" +
                if (skipped > 0 && !delete) ". ${skipped} other match${if (skipped == 1) "es" else ""} stay${if (skipped == 1) "s" else ""} as they are." else "."
            val args = JSONObject(a.toString()).put("ids", JSONArray(hit.map { it.id }))
            return action.copy(args = args, summary = summary)
        } catch (e: AgentException) {
            return fail(e.message.orEmpty())
        }
    }

    /** Runs a prepared bulk action on exactly the ids [prepare] found. */
    suspend fun run(context: Context, a: JSONObject, delete: Boolean): String {
        val ids = a.optJSONArray("ids")?.let { arr -> (0 until arr.length()).map { arr.getString(it) } }.orEmpty()
        if (ids.isEmpty()) throw AgentException("This action was not checked first. Ask again.")
        val dao = AppDatabase.get(context).moneyDao()
        val byId = dao.allEntries().associateBy { it.id }
        val rows = ids.mapNotNull { byId[it] }
        if (rows.isEmpty()) throw AgentException("Those entries are gone.")
        if (delete) {
            rows.forEach { dao.deleteEntryById(it.id) }
            return "Deleted ${rows.size} entries"
        }
        val changes = resolve(dao, EntryFilter.fromJson(a.optJSONObject("filter")), a.optJSONObject("set") ?: JSONObject())
        val next = rows.map { changes.apply(it) }.filterIndexed { i, e -> e != rows[i] }
        dao.upsertEntries(next)
        AgentTools.ensureTags(dao, changes.tagsAdd)
        return "Changed ${next.size} entries: ${changes.describe()}"
    }
}
