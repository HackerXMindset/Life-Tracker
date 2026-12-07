package com.lifetracker.app.data

import android.content.Context
import java.time.LocalDate
import java.util.Locale
import java.util.UUID
import org.json.JSONObject

/**
 * Everything the Money tab lets you manage, for the assistant: people, money books, accounts, categories, tags, saved items and
 * the Money settings. Each tool does what the matching Money screen button does, through the same tables and helpers.
 */
object AgentMoney {
    private fun num(n: Double) = agentNum(n)

    private fun fold(s: String) = TrackerMigration.fold(s)

    private fun kindName(kind: Int) = if (kind == KIND_INCOME) "income" else "expense"

    // ---- what the assistant sees ----

    /** Books, account balances, people, tags, saved items and settings of the Money tab, as lines for the prompt. */
    suspend fun snapshot(context: Context): String {
        val dao = AppDatabase.get(context).moneyDao()
        val settings = MoneySettings(context)
        val open = settings.currentLedger
        val every = dao.allEntries()
        val out = StringBuilder()

        val books = dao.allLedgers()
        val mainStart = settings.startingBalance
        out.append("Books: ")
        out.append((listOf("${settings.mainLedgerName} (main) ${settings.currency} start ${num(mainStart)}" + if (open.isEmpty()) " [open]" else "") +
            books.map { it.name + " ${it.currency} start ${num(it.startBalance)}" + if (it.id == open) " [open]" else "" }).joinToString("; "))
        out.append('\n')

        val accounts = dao.allAccounts()
        if (accounts.isNotEmpty()) {
            out.append("Account balances (all books): " + accounts.joinToString(", ") {
                it.name + " " + num(MoneyStats.accountBalance(it, every)) + if (it.archived) " (hidden)" else ""
            } + "\n")
        }

        val inBook = every.filter { it.ledgerId == open }
        val people = MoneyStats.people(inBook, settings.knownPeople).take(30)
        if (people.isNotEmpty()) {
            out.append("People, all time in the open book (entries, received / spent of their money): " + people.joinToString(", ") { p ->
                p.name + " " + inBook.count { MoneyStats.samePerson(it.person, p.name) } + " entries, " + num(p.received) + "/" + num(p.spent)
            } + "\n")
        }
        if (inBook.isNotEmpty()) {
            val cats = dao.allCategories().associateBy { it.id }
            val perCategory = inBook.groupingBy { cats[it.categoryId]?.name ?: "(transfer)" }.eachCount().entries.sortedByDescending { it.value }.take(15)
            out.append("Open book: ${inBook.size} entries since ${inBook.minOf { it.date }}. Entries per category, all time: " + perCategory.joinToString(", ") { it.key + " " + it.value } + "\n")
        }

        val counts = MoneyTags.counts(every)
        val tagNames = (dao.allTags().map { it.name } + counts.keys).distinctBy { it.lowercase() }.take(30)
        if (tagNames.isNotEmpty()) out.append("Tags: " + tagNames.joinToString(", ") { it + " (" + (counts[it] ?: 0) + ")" } + "\n")

        val cats = dao.allCategories().associateBy { it.id }
        val items = dao.allItems().take(40)
        if (items.isNotEmpty()) {
            out.append("Saved items (monthly = posted by itself on its day; often = one tap to log):\n")
            items.forEach { i ->
                out.append("- ${i.name} | ${if (i.type == MoneyItemEntity.MONTHLY) "monthly, day ${i.chargeDay}" else "often"} | ${kindName(i.kind)} ${num(i.amount)} | ${cats[i.categoryId]?.name ?: "?"}" +
                    (if (i.archived) " | hidden" else "") + "\n")
            }
        }
        out.append("Money settings: month starts on day ${settings.monthStartDay}; ${settings.categoryColumns} category columns; budget on Home ${if (settings.showBudgetOnHome) "on" else "off"}\n")
        return out.toString()
    }

    // ---- finding things by name ----

    private suspend fun ledgerFor(context: Context, dao: MoneyDao, name: String): MoneyLedgerEntity? {
        // null stands for the main book; a missing book throws.
        val settings = MoneySettings(context)
        val w = fold(name)
        if (w.isEmpty()) throw AgentException("Which money book? I need its name.")
        if (w == "main" || w == fold(settings.mainLedgerName)) return null
        return AgentRules.match(dao.allLedgers(), name) { it.name } ?: throw AgentException("There is no money book called \"$name\".")
    }

    private suspend fun accountAny(dao: MoneyDao, name: String): MoneyAccountEntity {
        val all = dao.allAccounts()
        return AgentRules.match(all.filter { !it.archived }, name) { it.name } ?: AgentRules.match(all, name) { it.name }
            ?: throw AgentException("There is no account called \"$name\".")
    }

    private suspend fun categoryAny(dao: MoneyDao, kindWord: String, name: String): MoneyCategoryEntity {
        val all = dao.allCategories()
        val kinds = when (kindWord.trim().lowercase(Locale.ROOT)) {
            "income" -> listOf(KIND_INCOME)
            "expense" -> listOf(KIND_EXPENSE)
            else -> listOf(KIND_EXPENSE, KIND_INCOME)
        }
        for (k in kinds) {
            val pool = all.filter { it.kind == k }
            (AgentRules.match(pool.filter { !it.archived }, name) { it.name } ?: AgentRules.match(pool, name) { it.name })?.let { return it }
        }
        throw AgentException("There is no category called \"$name\".")
    }

    private suspend fun tagFor(dao: MoneyDao, name: String): String {
        val clean = name.trim().removePrefix("#")
        val names = (dao.allTags().map { it.name } + MoneyTags.counts(dao.taggedEntries()).keys).distinct()
        return AgentRules.match(names, clean) { it } ?: throw AgentException("There is no tag called \"$name\".")
    }

    private suspend fun itemFor(dao: MoneyDao, name: String): MoneyItemEntity {
        val all = dao.allItems()
        return AgentRules.match(all.filter { !it.archived }, name) { it.name } ?: AgentRules.match(all, name) { it.name }
            ?: throw AgentException("There is no saved item called \"$name\".")
    }

    private suspend fun personFor(context: Context, dao: MoneyDao, name: String): String {
        val names = (dao.allEntries().map { it.person.trim() } + MoneySettings(context).knownPeople).filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        return names.firstOrNull { MoneyStats.samePerson(it, name) } ?: AgentRules.match(names, name) { it }
            ?: throw AgentException("There is no person called \"$name\".")
    }

    /**
     * Checks the names a money-management action points at, without changing anything. Returns what is wrong, in words, or null.
     * Other problems (an empty name, a repeat) are found when it runs.
     */
    suspend fun validate(context: Context, tool: String, a: JSONObject): String? {
        val dao = AppDatabase.get(context).moneyDao()
        return try {
            when (tool) {
                "money_person_rename", "money_person_delete" -> personFor(context, dao, a.text("person"))
                "money_ledger_edit", "money_ledger_delete", "money_ledger_switch" -> ledgerFor(context, dao, a.text("ledger"))
                "money_account_edit", "money_account_delete" -> accountAny(dao, a.text("account"))
                "money_category_edit", "money_category_delete" -> categoryAny(dao, a.text("kind"), a.text("category"))
                "money_category_merge" -> { categoryAny(dao, a.text("kind"), a.text("from")); categoryAny(dao, a.text("kind"), a.text("to")) }
                "money_tag_edit", "money_tag_delete" -> tagFor(dao, a.text("tag"))
                "money_item_edit", "money_item_archive", "money_item_log", "money_item_delete" -> itemFor(dao, a.text("item"))
                "money_budget_delete" -> if (a.text("category").isNotEmpty()) categoryAny(dao, "expense", a.text("category")) else Unit
                else -> Unit
            }
            null
        } catch (e: AgentException) {
            e.message
        }
    }

    // ---- what the assistant does ----

    /** Runs a money-management tool; returns null when [tool] is not one of them. */
    suspend fun run(context: Context, tool: String, a: JSONObject): String? = when (tool) {
        "money_person_add" -> personAdd(context, a)
        "money_person_rename" -> personRename(context, a)
        "money_person_delete" -> personDelete(context, a)
        "money_ledger_add" -> ledgerAdd(context, a)
        "money_ledger_edit" -> ledgerEdit(context, a)
        "money_ledger_delete" -> ledgerDelete(context, a)
        "money_ledger_switch" -> ledgerSwitch(context, a)
        "money_account_edit" -> accountEdit(context, a)
        "money_account_delete" -> accountDelete(context, a)
        "money_category_edit" -> categoryEdit(context, a)
        "money_category_delete" -> categoryDelete(context, a)
        "money_category_merge" -> categoryMerge(context, a)
        "money_category_unused_delete" -> categoryUnusedDelete(context, a)
        "money_category_reorder" -> categoryReorder(context, a)
        "money_tag_add" -> tagAdd(context, a)
        "money_tag_edit" -> tagEdit(context, a)
        "money_tag_delete" -> tagDelete(context, a)
        "money_tag_unused_delete" -> tagUnusedDelete(context)
        "money_budget_delete" -> budgetDelete(context, a)
        "money_item_add" -> itemAdd(context, a)
        "money_item_edit" -> itemEdit(context, a)
        "money_item_archive" -> itemArchive(context, a)
        "money_item_log" -> itemLog(context, a)
        "money_item_delete" -> itemDelete(context, a)
        "money_settings" -> settingsSet(context, a)
        else -> null
    }

    // people

    private suspend fun personAdd(context: Context, a: JSONObject): String {
        val dao = AppDatabase.get(context).moneyDao()
        val name = a.text("name")
        if (name.isEmpty()) throw AgentException("The person needs a name.")
        val settings = MoneySettings(context)
        val known = (dao.allEntries().map { it.person } + settings.knownPeople).filter { it.isNotBlank() }
        if (known.any { MoneyStats.samePerson(it, name) }) throw AgentException("There is already a person called \"$name\".")
        settings.knownPeople = settings.knownPeople + name
        return "Added the person $name (People tab)"
    }

    private suspend fun personRename(context: Context, a: JSONObject): String {
        val dao = AppDatabase.get(context).moneyDao()
        val old = personFor(context, dao, a.text("person"))
        val name = a.text("name")
        if (name.isEmpty()) throw AgentException("I need the new name.")
        val settings = MoneySettings(context)
        val others = (dao.allEntries().map { it.person } + settings.knownPeople).filter { it.isNotBlank() && !MoneyStats.samePerson(it, old) }
        if (others.any { MoneyStats.samePerson(it, name) }) throw AgentException("There is already a person called \"$name\".")
        var moved = 0
        dao.allEntries().filter { MoneyStats.samePerson(it.person, old) }.forEach { dao.upsertEntry(it.copy(person = name)); moved += 1 }
        settings.knownPeople = settings.knownPeople.map { if (MoneyStats.samePerson(it, old)) name else it }
        return "Renamed $old to $name on $moved entr${if (moved == 1) "y" else "ies"}"
    }

    private suspend fun personDelete(context: Context, a: JSONObject): String {
        val dao = AppDatabase.get(context).moneyDao()
        val old = personFor(context, dao, a.text("person"))
        var cleared = 0
        dao.allEntries().filter { MoneyStats.samePerson(it.person, old) }.forEach { dao.upsertEntry(it.copy(person = "")); cleared += 1 }
        val settings = MoneySettings(context)
        settings.knownPeople = settings.knownPeople.filterNot { MoneyStats.samePerson(it, old) }
        return "Removed the person $old (their $cleared entr${if (cleared == 1) "y stays" else "ies stay"}, with no person)"
    }

    // money books

    private suspend fun ledgerAdd(context: Context, a: JSONObject): String {
        val dao = AppDatabase.get(context).moneyDao()
        val settings = MoneySettings(context)
        val name = a.text("name").take(24)
        if (name.isEmpty()) throw AgentException("The money book needs a name.")
        if (fold(name) == fold(settings.mainLedgerName) || dao.allLedgers().any { fold(it.name) == fold(name) }) throw AgentException("There is already a money book called \"$name\".")
        val currency = a.text("currency").take(4).ifEmpty { settings.currency }
        val ledger = MoneyLedgerEntity(MoneyStats.newId(), name, currency, a.number("balance") ?: 0.0, dao.maxLedgerOrder() + 1)
        dao.upsertLedger(ledger)
        settings.currentLedger = ledger.id
        return "Made the money book $name ($currency) and opened it"
    }

    private suspend fun ledgerEdit(context: Context, a: JSONObject): String {
        val dao = AppDatabase.get(context).moneyDao()
        val settings = MoneySettings(context)
        val book = ledgerFor(context, dao, a.text("ledger"))
        val name = a.text("name").take(24)
        val currency = a.text("currency").take(4)
        val start = a.number("balance")
        if (name.isEmpty() && currency.isEmpty() && start == null) throw AgentException("Nothing to change on that money book.")
        val taken = (dao.allLedgers().filter { it.id != book?.id }.map { it.name } + if (book != null) listOf(settings.mainLedgerName) else emptyList())
        if (name.isNotEmpty() && taken.any { fold(it) == fold(name) }) throw AgentException("There is already a money book called \"$name\".")
        return if (book == null) {
            if (name.isNotEmpty()) settings.mainLedgerName = name
            if (currency.isNotEmpty()) settings.currency = currency
            if (start != null) settings.startingBalance = start
            "Changed the main money book: ${settings.mainLedgerName} ${settings.currency}, start ${num(settings.startingBalance)}"
        } else {
            val next = book.copy(name = name.ifEmpty { book.name }, currency = currency.ifEmpty { book.currency }, startBalance = start ?: book.startBalance)
            dao.upsertLedger(next)
            "Changed the money book ${next.name}: ${next.currency}, start ${num(next.startBalance)}"
        }
    }

    private suspend fun ledgerDelete(context: Context, a: JSONObject): String {
        val dao = AppDatabase.get(context).moneyDao()
        val book = ledgerFor(context, dao, a.text("ledger")) ?: throw AgentException("The main money book cannot be deleted.")
        val settings = MoneySettings(context)
        val entries = dao.allEntries().count { it.ledgerId == book.id }
        if (settings.currentLedger == book.id) settings.currentLedger = ""
        dao.deleteEntriesOfLedger(book.id)
        dao.deleteBudgetsOfLedger(book.id)
        dao.deleteLedger(book.id)
        return "Deleted the money book ${book.name} with its $entries entr${if (entries == 1) "y" else "ies"} and budgets"
    }

    private suspend fun ledgerSwitch(context: Context, a: JSONObject): String {
        val dao = AppDatabase.get(context).moneyDao()
        val book = ledgerFor(context, dao, a.text("ledger"))
        val settings = MoneySettings(context)
        settings.currentLedger = book?.id.orEmpty()
        return "Opened the money book ${book?.name ?: settings.mainLedgerName}"
    }

    // accounts

    private suspend fun accountEdit(context: Context, a: JSONObject): String {
        val dao = AppDatabase.get(context).moneyDao()
        val old = accountAny(dao, a.text("account"))
        var next = old
        val name = a.text("name")
        if (name.isNotEmpty()) {
            if (dao.allAccounts().any { it.id != old.id && !it.archived && fold(it.name) == fold(name) }) throw AgentException("There is already an account called \"$name\".")
            next = next.copy(name = name)
        }
        a.text("type").lowercase(Locale.ROOT).takeIf { it in MoneyAccountTypes.all }?.let { next = next.copy(type = it) }
        a.number("balance")?.let { next = next.copy(startBalance = it) }
        a.flag("hidden")?.let { next = next.copy(archived = it) }
        if (next == old) throw AgentException("Nothing to change on ${old.name}.")
        dao.upsertAccount(next)
        return "Changed the account ${next.name} (${MoneyAccountTypes.label(next.type)}, starts at ${num(next.startBalance)})" + if (next.archived) ", hidden" else ""
    }

    private suspend fun accountDelete(context: Context, a: JSONObject): String {
        val dao = AppDatabase.get(context).moneyDao()
        val account = accountAny(dao, a.text("account"))
        val uses = dao.usesOfAccount(account.id)
        dao.clearAccountRef(account.id)
        dao.clearToAccountRef(account.id)
        dao.deleteAccount(account.id)
        return "Deleted the account ${account.name} ($uses entr${if (uses == 1) "y keeps" else "ies keep"} its money, with no account)"
    }

    // categories

    private suspend fun categoryEdit(context: Context, a: JSONObject): String {
        val dao = AppDatabase.get(context).moneyDao()
        val old = categoryAny(dao, a.text("kind"), a.text("category"))
        val all = dao.allCategories()
        var next = old
        val name = a.text("name")
        if (name.isNotEmpty()) {
            if (all.any { it.id != old.id && it.kind == old.kind && !it.archived && fold(it.name) == fold(name) }) throw AgentException("There is already a category called \"$name\".")
            next = next.copy(name = name)
        }
        if (a.has("parent")) {
            val parentName = a.text("parent")
            if (parentName.isEmpty()) {
                next = next.copy(parentId = "")
            } else {
                val parent = AgentRules.match(all.filter { it.kind == old.kind && it.parentId.isEmpty() && !it.archived && it.id != old.id }, parentName) { it.name }
                    ?: throw AgentException("There is no main category called \"$parentName\".")
                if (all.any { it.parentId == old.id }) throw AgentException("${old.name} has sub-categories of its own, so it cannot go under another category.")
                next = next.copy(parentId = parent.id, color = parent.color)
            }
        }
        a.flag("hidden")?.let { next = next.copy(archived = it) }
        if (next == old) throw AgentException("Nothing to change on ${old.name}.")
        dao.upsertCategory(next)
        return "Changed the ${kindName(old.kind)} category ${next.name}" + if (next.archived) " (hidden)" else ""
    }

    private suspend fun categoryDelete(context: Context, a: JSONObject): String {
        val dao = AppDatabase.get(context).moneyDao()
        val c = categoryAny(dao, a.text("kind"), a.text("category"))
        dao.liftChildren(c.id)
        return if (dao.usesOfCategory(c.id) == 0) {
            dao.deleteCategory(c.id)
            "Deleted the category ${c.name}"
        } else {
            dao.upsertCategory(c.copy(archived = true))
            "${c.name} is used by entries, so it is hidden instead of deleted (merge it into another category to empty it)"
        }
    }

    private suspend fun categoryMerge(context: Context, a: JSONObject): String {
        val dao = AppDatabase.get(context).moneyDao()
        val from = categoryAny(dao, a.text("kind"), a.text("from"))
        val to = categoryAny(dao, a.text("kind"), a.text("to"))
        if (from.id == to.id) throw AgentException("Those are the same category.")
        if (from.kind != to.kind) throw AgentException("A spending category and an income category cannot be merged.")
        val uses = dao.usesOfCategory(from.id)
        dao.migrateEntryCategory(from.id, to.id)
        dao.migrateItemCategory(from.id, to.id)
        return "Moved $uses entr${if (uses == 1) "y" else "ies"} from ${from.name} to ${to.name} (${from.name} is now empty; delete it if you want it gone)"
    }

    private suspend fun categoryUnusedDelete(context: Context, a: JSONObject): String {
        val dao = AppDatabase.get(context).moneyDao()
        val kind = if (a.text("kind").lowercase(Locale.ROOT) == "income") KIND_INCOME else KIND_EXPENSE
        val all = dao.allCategories().filter { it.kind == kind }
        val used = all.filter { dao.usesOfCategory(it.id) > 0 }.map { it.id }.toSet()
        val goes = MoneyCategories.unused(all, used)
        goes.forEach { dao.liftChildren(it.id); dao.deleteCategory(it.id) }
        return "Deleted ${goes.size} unused ${kindName(kind)} categor${if (goes.size == 1) "y" else "ies"}"
    }

    private suspend fun categoryReorder(context: Context, a: JSONObject): String {
        val dao = AppDatabase.get(context).moneyDao()
        val kind = if (a.text("kind").lowercase(Locale.ROOT) == "income") KIND_INCOME else KIND_EXPENSE
        val order = a.list("order")
        if (order.isEmpty()) throw AgentException("I need the new order of the categories.")
        val tops = dao.allCategories().filter { it.kind == kind && it.parentId.isEmpty() }.sortedWith(compareBy({ it.sortOrder }, { it.name }))
        val first = ArrayList<MoneyCategoryEntity>()
        order.forEach { n ->
            val c = AgentRules.match(tops, n) { it.name } ?: throw AgentException("There is no main ${kindName(kind)} category called \"$n\".")
            if (first.none { it.id == c.id }) first += c
        }
        val ordered = first + tops.filter { c -> first.none { it.id == c.id } }
        ordered.forEachIndexed { i, c -> if (c.sortOrder != i) dao.upsertCategory(c.copy(sortOrder = i)) }
        return "Reordered the ${kindName(kind)} categories: " + ordered.take(6).joinToString(", ") { it.name } + if (ordered.size > 6) "…" else ""
    }

    // tags

    private suspend fun tagAdd(context: Context, a: JSONObject): String {
        val dao = AppDatabase.get(context).moneyDao()
        val name = a.text("name").removePrefix("#").trim()
        val known = (dao.allTags().map { it.name } + MoneyTags.counts(dao.taggedEntries()).keys)
        MoneyTags.problem(name, dao.allTags().map { it.name })?.let { throw AgentException(it + ".") }
        dao.upsertTag(MoneyTagEntity(name, MoneyTags.colorAt(known.distinctBy { it.lowercase() }.size), dao.maxTagOrder() + 1))
        return "Added the tag $name"
    }

    private suspend fun tagEdit(context: Context, a: JSONObject): String {
        val dao = AppDatabase.get(context).moneyDao()
        val old = tagFor(dao, a.text("tag"))
        val name = a.text("name").removePrefix("#").trim()
        MoneyTags.problem(name, dao.allTags().map { it.name }.filterNot { it.equals(old, ignoreCase = true) })?.let { throw AgentException(it + ".") }
        if (name == old) throw AgentException("Nothing to change on the tag $old.")
        val row = dao.allTags().firstOrNull { it.name.equals(old, ignoreCase = true) }
        dao.deleteTag(old)
        dao.taggedEntries().forEach { e ->
            val renamed = MoneyTags.rename(e.tags, old, name)
            if (renamed != e.tags) dao.upsertEntry(e.copy(tags = renamed))
        }
        dao.upsertTag(MoneyTagEntity(name, row?.color ?: MoneyTags.colorAt(dao.allTags().size), row?.sortOrder ?: (dao.maxTagOrder() + 1)))
        return "Renamed the tag $old to $name on its entries"
    }

    private suspend fun tagDelete(context: Context, a: JSONObject): String {
        val dao = AppDatabase.get(context).moneyDao()
        val name = tagFor(dao, a.text("tag"))
        dao.deleteTag(name)
        var n = 0
        dao.taggedEntries().forEach { e ->
            val stripped = MoneyTags.remove(e.tags, name)
            if (stripped != e.tags) { dao.upsertEntry(e.copy(tags = stripped)); n += 1 }
        }
        return "Deleted the tag $name ($n entr${if (n == 1) "y keeps" else "ies keep"} its money, without the tag)"
    }

    private suspend fun tagUnusedDelete(context: Context): String {
        val dao = AppDatabase.get(context).moneyDao()
        val used = MoneyTags.counts(dao.taggedEntries()).keys.map { it.lowercase() }.toSet()
        val unused = dao.allTags().filter { it.name.lowercase() !in used }
        unused.forEach { dao.deleteTag(it.name) }
        return "Deleted ${unused.size} unused tag${if (unused.size == 1) "" else "s"}"
    }

    // budgets

    private suspend fun budgetDelete(context: Context, a: JSONObject): String {
        val dao = AppDatabase.get(context).moneyDao()
        val ledger = MoneySettings(context).currentLedger
        val catName = a.text("category")
        if (catName.isEmpty()) {
            val had = dao.allBudgets().filter { it.ledgerId == ledger }
            if (had.isEmpty()) throw AgentException("There is no budget in the open book.")
            dao.deleteBudgetsOfLedger(ledger)
            return "Deleted the total budget and the category budgets with it"
        }
        val cat = categoryAny(dao, "expense", catName)
        val budget = dao.allBudgets().firstOrNull { it.ledgerId == ledger && it.categoryId == cat.id } ?: throw AgentException("${cat.name} has no budget in the open book.")
        dao.deleteBudget(budget.id)
        return "Deleted the budget for ${cat.name}"
    }

    // saved items

    private fun sourceOf(a: JSONObject, fallback: Int): Int = when (a.text("source").lowercase(Locale.ROOT)) {
        "mine", "my" -> SOURCE_MINE
        "other", "someone" -> SOURCE_OTHER
        "unsure" -> SOURCE_UNSURE
        else -> fallback
    }

    private fun day(raw: String, label: String): LocalDate = runCatching { LocalDate.parse(raw) }.getOrNull() ?: throw AgentException("The $label \"$raw\" is not a date I can read.")

    private suspend fun itemAdd(context: Context, a: JSONObject): String {
        val dao = AppDatabase.get(context).moneyDao()
        val name = a.text("name")
        if (name.isEmpty()) throw AgentException("The saved item needs a name.")
        val amount = a.number("amount")?.takeIf { it > 0 } ?: throw AgentException("The saved item needs an amount above zero.")
        val monthly = a.text("type").lowercase(Locale.ROOT) == "monthly"
        val kind = if (a.text("kind").lowercase(Locale.ROOT) == "income") KIND_INCOME else KIND_EXPENSE
        val category = AgentRules.match(dao.allCategories().filter { it.kind == kind && !it.archived }, a.text("category")) { it.name }
            ?: throw AgentException("There is no ${kindName(kind)} category called \"${a.text("category")}\".")
        val type = if (monthly) MoneyItemEntity.MONTHLY else MoneyItemEntity.OFTEN
        if (dao.allItems().any { !it.archived && it.type == type && fold(it.name) == fold(name) }) throw AgentException("There is already a saved item called \"$name\".")
        val chargeDay = if (monthly) (a.number("charge_day")?.toInt() ?: 1) else 0
        if (monthly && chargeDay !in 1..31) throw AgentException("The day must be between 1 and 31.")
        val start = if (monthly) (if (a.text("start").isEmpty()) LocalDate.now() else day(a.text("start"), "start date")) else null
        val end = if (monthly && a.text("end").isNotEmpty()) day(a.text("end"), "end date") else null
        if (start != null && end != null && end.isBefore(start)) throw AgentException("The end date is before the start date.")
        val source = if (kind == KIND_EXPENSE) sourceOf(a, SOURCE_MINE) else SOURCE_MINE
        val item = MoneyItemEntity(
            id = MoneyStats.newId(), name = name, kind = kind, categoryId = category.id, amount = amount, type = type, chargeDay = chargeDay,
            startDate = start?.toString().orEmpty(), endDate = end?.toString().orEmpty(), lastPosted = "", archived = false,
            sortOrder = dao.maxItemOrder() + 1, source = source, paidBy = if (source == SOURCE_OTHER) a.text("paid_by") else "",
        )
        dao.upsertItem(item)
        var extra = ""
        if (monthly) {
            val added = runCatching { MoneyPoster.postDue(context) }.getOrDefault(0)
            if (added > 0) extra = " ($added entr${if (added == 1) "y" else "ies"} already due were added)"
        } else if (a.flag("log_now") == true) {
            dao.upsertEntry(entryFor(context, item, amount))
            extra = " and logged it once for today"
        }
        return "Saved the ${if (monthly) "monthly" else "often"} item $name · ${num(amount)} (${category.name})$extra"
    }

    private suspend fun itemEdit(context: Context, a: JSONObject): String {
        val dao = AppDatabase.get(context).moneyDao()
        val old = itemFor(dao, a.text("item"))
        var next = old
        if (a.text("name").isNotEmpty()) next = next.copy(name = a.text("name"))
        a.number("amount")?.let { if (it <= 0) throw AgentException("The amount must be above zero.") else next = next.copy(amount = it) }
        if (a.text("kind").isNotEmpty()) {
            val kind = if (a.text("kind").lowercase(Locale.ROOT) == "income") KIND_INCOME else KIND_EXPENSE
            if (kind != old.kind && a.text("category").isEmpty()) throw AgentException("Changing between spending and income needs a new category too.")
            next = next.copy(kind = kind)
            if (kind == KIND_INCOME) next = next.copy(source = SOURCE_MINE, paidBy = "")
        }
        if (a.text("category").isNotEmpty()) {
            val c = AgentRules.match(dao.allCategories().filter { it.kind == next.kind && !it.archived }, a.text("category")) { it.name }
                ?: throw AgentException("There is no ${kindName(next.kind)} category called \"${a.text("category")}\".")
            next = next.copy(categoryId = c.id)
        }
        if (old.type == MoneyItemEntity.MONTHLY) {
            a.number("charge_day")?.toInt()?.let { if (it !in 1..31) throw AgentException("The day must be between 1 and 31.") else next = next.copy(chargeDay = it) }
            if (a.text("start").isNotEmpty()) next = next.copy(startDate = day(a.text("start"), "start date").toString())
            if (a.has("end")) next = next.copy(endDate = if (a.text("end").isEmpty()) "" else day(a.text("end"), "end date").toString())
            if (next.endDate.isNotEmpty() && next.startDate.isNotEmpty() && LocalDate.parse(next.endDate).isBefore(LocalDate.parse(next.startDate))) throw AgentException("The end date is before the start date.")
        }
        if (next.kind == KIND_EXPENSE && (a.text("source").isNotEmpty() || a.has("paid_by"))) {
            val source = sourceOf(a, next.source)
            next = next.copy(source = source, paidBy = if (source == SOURCE_OTHER) (if (a.has("paid_by")) a.text("paid_by") else next.paidBy) else "")
        }
        if (next == old) throw AgentException("Nothing to change on ${old.name}.")
        dao.upsertItem(next)
        return "Changed the saved item ${next.name} · ${num(next.amount)}"
    }

    private suspend fun itemArchive(context: Context, a: JSONObject): String {
        val dao = AppDatabase.get(context).moneyDao()
        val item = itemFor(dao, a.text("item"))
        val hide = a.flag("hidden") ?: true
        if (item.archived == hide) throw AgentException("${item.name} is already ${if (hide) "hidden" else "showing"}.")
        dao.upsertItem(item.copy(archived = hide))
        if (!hide && item.type == MoneyItemEntity.MONTHLY) runCatching { MoneyPoster.postDue(context) }
        return if (hide) "Hid the saved item ${item.name} (a hidden monthly item stops posting)" else "Showing the saved item ${item.name} again"
    }

    private suspend fun itemLog(context: Context, a: JSONObject): String {
        val dao = AppDatabase.get(context).moneyDao()
        val item = itemFor(dao, a.text("item"))
        if (item.type != MoneyItemEntity.OFTEN) throw AgentException("${item.name} is a monthly item: it posts by itself. Add a money entry instead.")
        val amount = a.number("amount")?.takeIf { it > 0 } ?: item.amount
        dao.upsertEntry(entryFor(context, item, amount))
        return "Logged ${item.name} · ${num(amount)} for today"
    }

    private suspend fun itemDelete(context: Context, a: JSONObject): String {
        val dao = AppDatabase.get(context).moneyDao()
        val item = itemFor(dao, a.text("item"))
        dao.deleteItem(item.id)
        return "Deleted the saved item ${item.name} (entries it already made stay)"
    }

    private fun entryFor(context: Context, item: MoneyItemEntity, amount: Double) = MoneyEntryEntity(
        id = UUID.randomUUID().toString(), date = LocalDate.now().toString(), kind = item.kind, categoryId = item.categoryId, name = item.name,
        amount = amount, note = "", itemId = item.id, source = item.source, paidBy = item.paidBy, ledgerId = MoneySettings(context).currentLedger,
    )

    // settings

    private suspend fun settingsSet(context: Context, a: JSONObject): String {
        val settings = MoneySettings(context)
        val dao = AppDatabase.get(context).moneyDao()
        val said = ArrayList<String>()
        val open = settings.currentLedger
        a.text("currency").takeIf { it.isNotEmpty() }?.let { symbol ->
            if (open.isEmpty()) settings.currency = symbol
            else dao.allLedgers().firstOrNull { it.id == open }?.let { dao.upsertLedger(it.copy(currency = symbol.trim().take(4).ifEmpty { it.currency })) }
            said += "currency $symbol"
        }
        a.number("starting_balance")?.let { v ->
            if (open.isEmpty()) settings.startingBalance = v
            else dao.allLedgers().firstOrNull { it.id == open }?.let { dao.upsertLedger(it.copy(startBalance = v)) }
            said += "starting balance ${num(v)}"
        }
        a.number("month_start_day")?.toInt()?.let {
            if (it !in 1..28) throw AgentException("The month can start on a day from 1 to 28.")
            settings.monthStartDay = it
            said += "month starts on day $it"
        }
        a.number("columns")?.toInt()?.let {
            if (it != 4 && it != 5) throw AgentException("The Add screen shows 4 or 5 columns of categories.")
            settings.categoryColumns = it
            said += "$it category columns"
        }
        a.flag("show_budget_on_home")?.let { settings.showBudgetOnHome = it; said += "budget on Home ${if (it) "on" else "off"}" }
        if (said.isEmpty()) throw AgentException("Nothing to change in the Money settings.")
        return "Money settings: " + said.joinToString(", ")
    }
}
