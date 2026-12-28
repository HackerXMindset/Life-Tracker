package com.lifetracker.app.money

import com.lifetracker.app.data.BcCalc
import com.lifetracker.app.data.DefaultMoneyCategories
import com.lifetracker.app.data.KIND_EXPENSE
import com.lifetracker.app.data.KIND_TRANSFER
import com.lifetracker.app.data.MoneyAccountEntity
import com.lifetracker.app.data.MoneyBudgetEntity
import com.lifetracker.app.data.MoneyCategoryEntity
import com.lifetracker.app.data.MoneyDao
import com.lifetracker.app.data.MoneyEntryEntity
import com.lifetracker.app.data.MoneyItemEntity
import com.lifetracker.app.data.MoneyLedgerEntity
import com.lifetracker.app.data.MoneyStats
import com.lifetracker.app.data.MoneyTagEntity
import com.lifetracker.app.data.MoneyTags
import com.lifetracker.app.data.Recurring
import com.lifetracker.app.data.SOURCE_MINE
import com.lifetracker.app.data.SOURCE_OTHER
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Everything the Money page shows, for one money book ([ledger]; "" is the main one). */
data class MoneyBook(
    val categories: List<MoneyCategoryEntity>,
    val items: List<MoneyItemEntity>,
    /** Newest first. */
    val entries: List<MoneyEntryEntity>,
    val accounts: List<MoneyAccountEntity>,
    val tags: List<MoneyTagEntity> = emptyList(),
    val budgets: List<MoneyBudgetEntity> = emptyList(),
    val ledgers: List<MoneyLedgerEntity> = emptyList(),
    /** Every book's entries: an account holds money across books. */
    val everyEntry: List<MoneyEntryEntity> = entries,
    val ledger: String = "",
) {
    fun category(id: String): MoneyCategoryEntity? = categories.firstOrNull { it.id == id }
    fun account(id: String): MoneyAccountEntity? = accounts.firstOrNull { it.id == id }
}

/** The money log of the PC: the phone's tables and the phone's own rules (the mirrored `Money*.kt` files). */
class MoneyBoard(private val dao: MoneyDao, private val now: () -> LocalDate = LocalDate::now) {
    private val posting = Mutex()

    fun today(): LocalDate = now()

    /** The book [ledger], or the main one when that book is gone. */
    fun watch(ledger: String = ""): Flow<MoneyBook> {
        val core = combine(dao.observeCategories(), dao.observeItems(), dao.observeAllEntries(), dao.observeAccounts()) { categories, items, entries, accounts ->
            MoneyBook(categories, items, entries, accounts)
        }
        return combine(core, dao.observeTags(), dao.observeBudgets(), dao.observeLedgers()) { book, tags, budgets, ledgers ->
            val open = if (ledgers.any { it.id == ledger }) ledger else ""
            book.copy(
                entries = book.everyEntry.filter { it.ledgerId == open }, tags = tags,
                budgets = budgets.filter { it.ledgerId == open }, ledgers = ledgers, ledger = open,
            )
        }
    }

    /** Puts in the phone's starter categories the first time, then adds whatever monthly items have come due. */
    suspend fun start() {
        posting.withLock { if (dao.allCategories().isEmpty()) dao.upsertCategories(DefaultMoneyCategories.list) }
        postDue()
    }

    /** Safe to run as often as you like: each month's entry has a fixed id. Returns how many were added. */
    suspend fun postDue(): Int = posting.withLock {
        var added = 0
        for (item in dao.allItems()) {
            val plan = Recurring.plan(item, today())
            if (plan.entries.isNotEmpty()) {
                dao.upsertEntries(plan.entries)
                added += plan.entries.size
            }
            if (plan.lastPosted != item.lastPosted) dao.upsertItem(item.copy(lastPosted = plan.lastPosted))
        }
        added
    }

    // ---- entries ----

    /** Saves a new or changed entry, giving a new tag name its row and colour as the phone does. */
    suspend fun save(entry: MoneyEntryEntity) {
        dao.upsertEntry(entry)
        val known = dao.allTags()
        var order = dao.maxTagOrder()
        var count = known.size
        MoneyTags.split(entry.tags).forEach { name ->
            if (known.none { it.name.equals(name, ignoreCase = true) }) {
                dao.upsertTag(MoneyTagEntity(name, MoneyTags.colorAt(count++), ++order))
            }
        }
    }

    suspend fun delete(entry: MoneyEntryEntity) = dao.deleteEntry(entry)

    // ---- saved items ----

    /** Saves a monthly or quick item. A monthly one adds what is already due; a new quick one can be logged once now. */
    suspend fun saveItem(item: MoneyItemEntity, logNow: Boolean, ledger: String = "") {
        val placed = if (item.sortOrder < 0) item.copy(sortOrder = dao.maxItemOrder() + 1) else item
        dao.upsertItem(placed)
        if (placed.type == MoneyItemEntity.MONTHLY) postDue() else if (logNow) log(placed, ledger)
    }

    /** Logs a saved item for today and returns the entry, so it can be taken back. */
    suspend fun log(item: MoneyItemEntity, ledger: String = ""): MoneyEntryEntity {
        val entry = MoneyEntryEntity(
            id = MoneyStats.newId(), date = today().toString(), kind = item.kind, categoryId = item.categoryId, name = item.name,
            amount = item.amount, note = "", itemId = item.id, source = item.source, paidBy = item.paidBy, ledgerId = ledger,
        )
        dao.upsertEntry(entry)
        return entry
    }

    suspend fun setItemHidden(item: MoneyItemEntity, hidden: Boolean) {
        dao.upsertItem(item.copy(archived = hidden))
        if (!hidden && item.type == MoneyItemEntity.MONTHLY) postDue()
    }

    /** The entries it already made stay. */
    suspend fun deleteItem(item: MoneyItemEntity) = dao.deleteItem(item.id)

    // ---- categories ----

    suspend fun saveCategory(category: MoneyCategoryEntity) {
        dao.upsertCategory(if (category.sortOrder < 0) category.copy(sortOrder = dao.maxCategoryOrder(category.kind) + 1) else category)
    }

    /** Deletes a category nothing uses; one in use is hidden instead. True when it was deleted. */
    suspend fun removeCategory(category: MoneyCategoryEntity): Boolean {
        dao.liftChildren(category.id)
        if (dao.usesOfCategory(category.id) == 0) {
            dao.deleteCategory(category.id)
            return true
        }
        dao.upsertCategory(category.copy(archived = true, parentId = ""))
        return false
    }

    // ---- budgets ----

    /** Saves the total budget ([categoryId] "") or one category's; a second one for the same place replaces the first. */
    suspend fun saveBudget(ledger: String, categoryId: String, amount: Double) {
        val same = dao.allBudgets().filter { it.categoryId == categoryId && it.ledgerId == ledger }
        val before = same.firstOrNull()
        same.drop(1).forEach { dao.deleteBudget(it.id) }
        dao.upsertBudget(before?.copy(amount = amount) ?: MoneyBudgetEntity(MoneyStats.newId(), categoryId, amount, System.currentTimeMillis(), ledger))
    }

    /** Deleting the total budget deletes the category budgets with it, as on the phone. */
    suspend fun deleteBudget(budget: MoneyBudgetEntity) {
        if (budget.categoryId.isEmpty()) dao.deleteBudgetsOfLedger(budget.ledgerId) else dao.deleteBudget(budget.id)
    }

    // ---- tags ----

    /** Saves a tag's name and colour; entries follow a rename. */
    suspend fun saveTag(name: String, color: Long, oldName: String?) {
        val known = dao.allTags()
        val before = known.firstOrNull { it.name == (oldName ?: name) }
        if (oldName != null && oldName != name) {
            dao.deleteTag(oldName)
            dao.taggedEntries().forEach { e ->
                val renamed = MoneyTags.rename(e.tags, oldName, name)
                if (renamed != e.tags) dao.upsertEntry(e.copy(tags = renamed))
            }
        }
        dao.upsertTag(MoneyTagEntity(name, color, before?.sortOrder ?: (dao.maxTagOrder() + 1)))
    }

    /** Entries stay; they just lose the tag. */
    suspend fun deleteTag(name: String) {
        dao.deleteTag(name)
        dao.taggedEntries().forEach { e ->
            val stripped = MoneyTags.remove(e.tags, name)
            if (stripped != e.tags) dao.upsertEntry(e.copy(tags = stripped))
        }
    }

    // ---- money books ----

    /** Saves an extra book and returns its id. */
    suspend fun saveLedger(before: MoneyLedgerEntity?, name: String, currency: String, start: Double): String {
        val book = before?.copy(name = name, currency = currency, startBalance = start)
            ?: MoneyLedgerEntity(MoneyStats.newId(), name, currency, start, dao.maxLedgerOrder() + 1)
        dao.upsertLedger(book)
        return book.id
    }

    /** Deletes a book with its entries and budgets. The main book cannot be deleted. */
    suspend fun deleteLedger(id: String) {
        if (id.isEmpty()) return
        dao.deleteEntriesOfLedger(id)
        dao.deleteBudgetsOfLedger(id)
        dao.deleteLedger(id)
    }

    // ---- accounts ----

    suspend fun saveAccount(account: MoneyAccountEntity) {
        dao.upsertAccount(if (account.sortOrder < 0) account.copy(sortOrder = dao.maxAccountOrder() + 1) else account)
    }

    /** Its entries are kept but stop naming it. */
    suspend fun deleteAccount(account: MoneyAccountEntity) {
        dao.clearAccountRef(account.id)
        dao.clearToAccountRef(account.id)
        dao.deleteAccount(account.id)
    }
}

/** What is typed in the entry form. [build] turns it into an entry, or says what is missing. */
data class EntryDraft(
    val kind: Int = KIND_EXPENSE,
    val amount: String = "",
    val name: String = "",
    val categoryId: String = "",
    val date: String = "",
    val accountId: String = "",
    val toAccountId: String = "",
    val person: String = "",
    val source: Int = SOURCE_MINE,
    val paidBy: String = "",
    val tags: String = "",
    val note: String = "",
    val excludeFromBudget: Boolean = false,
) {
    class Built(val entry: MoneyEntryEntity?, val problem: String?)

    /** [before] is the entry being changed: what the form does not show (its book and saved item) stays. */
    fun build(before: MoneyEntryEntity?, categories: List<MoneyCategoryEntity>): Built {
        fun problem(text: String) = Built(null, text)
        val value = typedAmount(amount) ?: return problem("Enter an amount above zero, like 120 or 45+30.")
        val day = runCatching { LocalDate.parse(date.trim()) }.getOrNull() ?: return problem("Write the date as 2026-12-28.")
        val transfer = kind == KIND_TRANSFER
        val expense = kind == KIND_EXPENSE
        val category = categories.firstOrNull { it.id == categoryId && it.kind == kind }
        if (transfer && (accountId.isEmpty() || toAccountId.isEmpty() || accountId == toAccountId)) {
            return problem("Choose two different accounts.")
        }
        if (!transfer && category == null) return problem("Choose a category.")
        val start = before ?: MoneyEntryEntity(MoneyStats.newId(), "", kind, "", "", 0.0, "", "")
        return Built(
            start.copy(
                date = day.toString(), kind = kind, categoryId = if (transfer) "" else category!!.id,
                name = name.trim().ifEmpty { if (transfer) "Transfer" else category!!.name },
                amount = value, note = note.trim(),
                source = if (expense) source else SOURCE_MINE,
                paidBy = if (expense && source == SOURCE_OTHER) paidBy.trim() else "",
                person = if (!transfer && (!expense || source == SOURCE_MINE)) person.trim() else "",
                accountId = accountId, toAccountId = if (transfer) toAccountId else "",
                tags = MoneyTags.join(MoneyTags.split(tags)),
                excludeFromBudget = expense && excludeFromBudget,
            ),
            null,
        )
    }

    companion object {
        fun of(e: MoneyEntryEntity) = EntryDraft(
            kind = e.kind, amount = MoneyStats.amountText(e.amount), name = e.name, categoryId = e.categoryId, date = e.date,
            accountId = e.accountId, toAccountId = e.toAccountId, person = e.person, source = e.source, paidBy = e.paidBy,
            tags = e.tags.replace(",", ", "), note = e.note, excludeFromBudget = e.excludeFromBudget,
        )
    }
}

private val SUM = Regex("""(\d+(\.\d{0,2})?|\.\d{1,2})([-+*xX×÷/](\d+(\.\d{0,2})?|\.\d{1,2}))*""")

/** An amount or a sum typed on the keyboard ("1,250" or "120+45"), worked out by the phone's own calculator; null when it is not one. */
fun typedAmount(text: String): Double? {
    val clean = text.filterNot { it == ',' || it.isWhitespace() }
    if (!SUM.matches(clean)) return null
    var calc = BcCalc()
    for (c in clean) {
        calc = when (c) {
            in '0'..'9' -> calc.digit(c)
            '.' -> calc.dot()
            '*', 'x', 'X' -> calc.operator('×')
            '/' -> calc.operator('÷')
            else -> calc.operator(c)
        }
    }
    return calc.value().takeIf { it > 0 && it < 1e12 }
}
