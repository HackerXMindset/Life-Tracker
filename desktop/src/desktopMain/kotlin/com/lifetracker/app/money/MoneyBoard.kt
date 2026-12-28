package com.lifetracker.app.money

import com.lifetracker.app.data.BcCalc
import com.lifetracker.app.data.DefaultMoneyCategories
import com.lifetracker.app.data.KIND_EXPENSE
import com.lifetracker.app.data.KIND_TRANSFER
import com.lifetracker.app.data.MoneyAccountEntity
import com.lifetracker.app.data.MoneyCategoryEntity
import com.lifetracker.app.data.MoneyDao
import com.lifetracker.app.data.MoneyEntryEntity
import com.lifetracker.app.data.MoneyItemEntity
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

/** Everything the Money page shows. Only the main money book: the phone's extra books are not on the PC yet. */
data class MoneyBook(
    val categories: List<MoneyCategoryEntity>,
    val items: List<MoneyItemEntity>,
    /** Newest first. */
    val entries: List<MoneyEntryEntity>,
    val accounts: List<MoneyAccountEntity>,
) {
    fun category(id: String): MoneyCategoryEntity? = categories.firstOrNull { it.id == id }
    fun account(id: String): MoneyAccountEntity? = accounts.firstOrNull { it.id == id }
}

/** The money log of the PC: the phone's tables and the phone's own rules (the mirrored `Money*.kt` files). */
class MoneyBoard(private val dao: MoneyDao, private val now: () -> LocalDate = LocalDate::now) {
    private val posting = Mutex()

    fun today(): LocalDate = now()

    fun watch(): Flow<MoneyBook> =
        combine(dao.observeCategories(), dao.observeItems(), dao.observeAllEntries(), dao.observeAccounts()) { categories, items, entries, accounts ->
            MoneyBook(categories, items, entries.filter { it.ledgerId.isEmpty() }, accounts)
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
    suspend fun saveItem(item: MoneyItemEntity, logNow: Boolean) {
        val placed = if (item.sortOrder < 0) item.copy(sortOrder = dao.maxItemOrder() + 1) else item
        dao.upsertItem(placed)
        if (placed.type == MoneyItemEntity.MONTHLY) postDue() else if (logNow) log(placed)
    }

    /** Logs a saved item for today and returns the entry, so it can be taken back. */
    suspend fun log(item: MoneyItemEntity): MoneyEntryEntity {
        val entry = MoneyEntryEntity(
            id = MoneyStats.newId(), date = today().toString(), kind = item.kind, categoryId = item.categoryId, name = item.name,
            amount = item.amount, note = "", itemId = item.id, source = item.source, paidBy = item.paidBy,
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
) {
    class Built(val entry: MoneyEntryEntity?, val problem: String?)

    /** [before] is the entry being changed: what the form does not show (its book, saved item, budget mark) stays. */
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
            ),
            null,
        )
    }

    companion object {
        fun of(e: MoneyEntryEntity) = EntryDraft(
            kind = e.kind, amount = MoneyStats.amountText(e.amount), name = e.name, categoryId = e.categoryId, date = e.date,
            accountId = e.accountId, toAccountId = e.toAccountId, person = e.person, source = e.source, paidBy = e.paidBy,
            tags = e.tags.replace(",", ", "), note = e.note,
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
