package com.lifetracker.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lifetracker.app.data.AppDatabase
import com.lifetracker.app.data.MoneyAccountEntity
import com.lifetracker.app.data.MoneyBudgetEntity
import com.lifetracker.app.data.MoneyCategories
import com.lifetracker.app.data.MoneyLedgerEntity
import com.lifetracker.app.data.MoneyCategoryEntity
import com.lifetracker.app.data.MoneyEntryEntity
import com.lifetracker.app.data.MoneyItemEntity
import com.lifetracker.app.data.MoneyPoster
import com.lifetracker.app.data.MoneyRange
import com.lifetracker.app.data.MoneySettings
import com.lifetracker.app.data.MoneyStats
import com.lifetracker.app.data.MoneyTagEntity
import com.lifetracker.app.data.MoneyTags
import com.lifetracker.app.data.MoneyViews
import com.lifetracker.app.data.Period
import com.lifetracker.app.data.RangeChoice
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MoneyViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = AppDatabase.get(app).moneyDao()
    private val settings = MoneySettings(app)

    private val peopleFlow = MutableStateFlow(settings.knownPeople)
    /** People added by name (the rest are known from the entries). */
    val knownPeople: StateFlow<List<String>> = peopleFlow

    // Settings can also change from outside this screen (the assistant does): read them again whenever they do.
    private val stopListening = settings.listen {
        ledgerFlow.value = settings.currentLedger
        mainNameFlow.value = settings.mainLedgerName
        mainCurrencyFlow.value = settings.currency
        mainStartFlow.value = settings.startingBalance
        columnsFlow.value = settings.categoryColumns
        showBudgetFlow.value = settings.showBudgetOnHome
        startDayFlow.value = settings.monthStartDay
        peopleFlow.value = settings.knownPeople
    }

    override fun onCleared() {
        stopListening()
        super.onCleared()
    }

    private val selectedPeriod = MutableStateFlow(Period.Month)
    val period: StateFlow<Period> = selectedPeriod

    /** Any day inside the period being shown. */
    private val selectedAnchor = MutableStateFlow(LocalDate.now())
    val anchor: StateFlow<LocalDate> = selectedAnchor

    private fun <T> share(initial: T, flow: Flow<T>): StateFlow<T> =
        flow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    // Money books. "" is the main book; its name, currency and starting money live in the settings, the others in rows.
    private val ledgerFlow = MutableStateFlow(settings.currentLedger)
    /** The open money book ("" = the main one). */
    val ledgerId: StateFlow<String> = ledgerFlow
    /** The extra money books. */
    val ledgers: StateFlow<List<MoneyLedgerEntity>> = share(emptyList(), dao.observeLedgers())
    private val mainNameFlow = MutableStateFlow(settings.mainLedgerName)
    val mainLedgerName: StateFlow<String> = mainNameFlow
    private val mainCurrencyFlow = MutableStateFlow(settings.currency)
    private val mainStartFlow = MutableStateFlow(settings.startingBalance)

    /** The main book's currency (the others have their own). */
    val mainCurrency: StateFlow<String> = mainCurrencyFlow
    val mainStartingBalance: StateFlow<Double> = mainStartFlow

    /** The name of the open book. */
    val ledgerName: StateFlow<String> = share(
        settings.mainLedgerName,
        combine(ledgerFlow, ledgers, mainNameFlow) { id, list, main -> if (id.isEmpty()) main else list.firstOrNull { it.id == id }?.name ?: main },
    )

    /** The currency of the open book. */
    val currency: StateFlow<String> = share(
        settings.currency,
        combine(ledgerFlow, ledgers, mainCurrencyFlow) { id, list, main -> if (id.isEmpty()) main else list.firstOrNull { it.id == id }?.currency ?: main },
    )

    fun switchLedger(id: String) {
        settings.currentLedger = id
        ledgerFlow.value = id
    }

    /** Makes a new book and opens it. */
    fun addLedger(name: String, currency: String, start: Double) {
        viewModelScope.launch {
            val ledger = MoneyLedgerEntity(MoneyStats.newId(), name.trim().take(24), currency.trim().take(4).ifEmpty { settings.currency }, start, dao.maxLedgerOrder() + 1)
            dao.upsertLedger(ledger)
            switchLedger(ledger.id)
        }
    }

    /** Renames a book and changes its currency and starting money. [id] "" is the main book. */
    fun editLedger(id: String, name: String, currency: String, start: Double) {
        if (id.isEmpty()) {
            settings.mainLedgerName = name; mainNameFlow.value = settings.mainLedgerName
            settings.currency = currency; mainCurrencyFlow.value = settings.currency
            settings.startingBalance = start; mainStartFlow.value = start
        } else viewModelScope.launch {
            dao.allLedgers().firstOrNull { it.id == id }?.let {
                dao.upsertLedger(it.copy(name = name.trim().take(24).ifEmpty { it.name }, currency = currency.trim().take(4).ifEmpty { it.currency }, startBalance = start))
            }
        }
    }

    /** Deletes a book with its entries and budgets. The main book cannot be deleted. */
    fun deleteLedger(id: String) {
        if (id.isEmpty()) return
        viewModelScope.launch {
            if (ledgerFlow.value == id) switchLedger("")
            dao.deleteEntriesOfLedger(id)
            dao.deleteBudgetsOfLedger(id)
            dao.deleteLedger(id)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val entries: StateFlow<List<MoneyEntryEntity>> = share(
        emptyList(),
        combine(
            combine(selectedPeriod, selectedAnchor) { p, a -> p to a }.flatMapLatest { (p, a) ->
                dao.entriesBetween(MoneyViews.start(p, a).toString(), MoneyViews.endExclusive(p, a).toString())
            },
            ledgerFlow,
        ) { list, ledger -> list.filter { it.ledgerId == ledger } },
    )

    /** The period just before the one shown, to say whether spending went up or down. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val previousEntries: StateFlow<List<MoneyEntryEntity>> = share(
        emptyList(),
        combine(
            combine(selectedPeriod, selectedAnchor) { p, a -> p to MoneyViews.shift(p, a, -1) }.flatMapLatest { (p, a) ->
                dao.entriesBetween(MoneyViews.start(p, a).toString(), MoneyViews.endExclusive(p, a).toString())
            },
            ledgerFlow,
        ) { list, ledger -> list.filter { it.ledgerId == ledger } },
    )

    /** Every entry of every money book, newest first (accounts hold money across books). */
    val everyEntry: StateFlow<List<MoneyEntryEntity>> = share(emptyList(), dao.observeAllEntries())

    /** Every entry of the open money book, newest first: the Money screen is your whole balance, not one period. */
    val allEntries: StateFlow<List<MoneyEntryEntity>> = share(
        emptyList(),
        combine(dao.observeAllEntries(), ledgerFlow) { list, ledger -> list.filter { it.ledgerId == ledger } },
    )

    /** Money you already had before you began logging, in the open book. */
    val startingBalance: StateFlow<Double> = share(
        settings.startingBalance,
        combine(ledgerFlow, ledgers, mainStartFlow) { id, list, main -> if (id.isEmpty()) main else list.firstOrNull { it.id == id }?.startBalance ?: 0.0 },
    )

    private val rangeFlow = MutableStateFlow(MoneyRange.parse(settings.rangeMode, settings.rangeFrom, settings.rangeTo))
    /** The stretch of time the Money screen shows. */
    val range: StateFlow<RangeChoice> = rangeFlow

    fun setRange(choice: RangeChoice) {
        settings.rangeMode = choice.mode.name
        settings.rangeFrom = choice.from?.toString().orEmpty()
        settings.rangeTo = choice.to?.toString().orEmpty()
        rangeFlow.value = choice
    }

    private val recentFlow = MutableStateFlow(settings.recentSearches)
    /** What was searched for lately, newest first. */
    val recentSearches: StateFlow<List<String>> = recentFlow

    fun rememberSearch(query: String) {
        settings.recentSearches = com.lifetracker.app.data.MoneyCalendar.remember(settings.recentSearches, query)
        recentFlow.value = settings.recentSearches
    }

    fun clearSearches() {
        settings.recentSearches = emptyList()
        recentFlow.value = emptyList()
    }

    val accounts: StateFlow<List<MoneyAccountEntity>> = share(emptyList(), dao.observeAccounts())

    private val columnsFlow = MutableStateFlow(settings.categoryColumns)
    /** Columns of categories on the Add screen (4 or 5). */
    val columns: StateFlow<Int> = columnsFlow

    fun setColumns(n: Int) {
        settings.categoryColumns = n
        columnsFlow.value = settings.categoryColumns
    }

    /** Saves an account. A new one (sortOrder -1) goes to the end of the list. */
    fun saveAccount(account: MoneyAccountEntity) {
        viewModelScope.launch {
            val placed = if (account.sortOrder < 0) account.copy(sortOrder = dao.maxAccountOrder() + 1) else account
            dao.upsertAccount(placed)
        }
    }

    val categories: StateFlow<List<MoneyCategoryEntity>> = share(emptyList(), dao.observeCategories())
    val items: StateFlow<List<MoneyItemEntity>> = share(emptyList(), dao.observeItems())

    init {
        // Add anything a monthly item has come due for since the app was last open.
        viewModelScope.launch { runCatching { MoneyPoster.postDue(app) } }
    }

    fun setPeriod(period: Period) {
        selectedPeriod.value = period
    }

    fun shift(n: Int) {
        selectedAnchor.value = MoneyViews.shift(selectedPeriod.value, selectedAnchor.value, n)
    }

    fun goToday() {
        selectedAnchor.value = LocalDate.now()
    }

    /** Opens a month directly (from a bar of the year view). */
    fun open(period: Period, day: LocalDate) {
        selectedPeriod.value = period
        selectedAnchor.value = day
    }

    fun setStartingBalance(value: Double) {
        val id = ledgerFlow.value
        if (id.isEmpty()) {
            settings.startingBalance = value
            mainStartFlow.value = value
        } else viewModelScope.launch { ledgers.value.firstOrNull { it.id == id }?.let { dao.upsertLedger(it.copy(startBalance = value)) } }
    }

    fun setCurrency(symbol: String) {
        val id = ledgerFlow.value
        if (id.isEmpty()) {
            settings.currency = symbol
            mainCurrencyFlow.value = settings.currency
        } else viewModelScope.launch {
            ledgers.value.firstOrNull { it.id == id }?.let { dao.upsertLedger(it.copy(currency = symbol.trim().take(4).ifEmpty { it.currency })) }
        }
    }

    fun addEntry(entry: MoneyEntryEntity) {
        viewModelScope.launch {
            // A new entry goes into the open book; an entry you edit keeps the book it is in.
            dao.upsertEntry(if (entry.ledgerId.isEmpty() && ledgerFlow.value.isNotEmpty()) entry.copy(ledgerId = ledgerFlow.value) else entry)
            ensureTags(MoneyTags.split(entry.tags))
        }
    }

    /** Gives every tag name that has no row of its own a row with the next colour. */
    private suspend fun ensureTags(names: List<String>) {
        if (names.isEmpty()) return
        val known = dao.allTags()
        var order = dao.maxTagOrder()
        var n = known.size
        names.forEach { name ->
            if (known.none { it.name.equals(name, ignoreCase = true) }) {
                order += 1
                dao.upsertTag(MoneyTagEntity(name, MoneyTags.colorAt(n), order))
                n += 1
            }
        }
    }

    val tags: StateFlow<List<MoneyTagEntity>> = share(emptyList(), dao.observeTags())

    /** The budgets of the open money book. */
    val budgets: StateFlow<List<MoneyBudgetEntity>> = share(
        emptyList(),
        combine(dao.observeBudgets(), ledgerFlow) { list, ledger -> list.filter { it.ledgerId == ledger } },
    )

    private val showBudgetFlow = MutableStateFlow(settings.showBudgetOnHome)
    val showBudgetOnHome: StateFlow<Boolean> = showBudgetFlow
    fun setShowBudgetOnHome(on: Boolean) { settings.showBudgetOnHome = on; showBudgetFlow.value = on }

    private val startDayFlow = MutableStateFlow(settings.monthStartDay)
    val monthStartDay: StateFlow<Int> = startDayFlow
    fun setMonthStartDay(day: Int) { settings.monthStartDay = day; startDayFlow.value = settings.monthStartDay }

    /** Saves a budget: a new one for [categoryId] ("" = the total), or the new amount of [existing]. */
    fun saveBudget(categoryId: String, amount: Double, existing: MoneyBudgetEntity?) {
        viewModelScope.launch {
            if (existing != null) {
                dao.upsertBudget(existing.copy(amount = amount))
            } else {
                // One total budget, and one per category: a second one replaces the first.
                val ledger = ledgerFlow.value
                dao.allBudgets().filter { it.categoryId == categoryId && it.ledgerId == ledger }.forEach { dao.deleteBudget(it.id) }
                dao.upsertBudget(MoneyBudgetEntity(MoneyStats.newId(), categoryId, amount, System.currentTimeMillis(), ledger))
            }
        }
    }

    /** Deleting the total budget deletes the category budgets with it, as in BeeCount. */
    fun deleteBudget(budget: MoneyBudgetEntity) {
        viewModelScope.launch {
            if (budget.categoryId.isEmpty()) dao.deleteBudgetsOfLedger(budget.ledgerId) else dao.deleteBudget(budget.id)
        }
    }

    /** Saves a tag. [oldName] is set when an existing tag is edited, so entries follow a rename. */
    fun saveTag(tag: MoneyTagEntity, oldName: String? = null) {
        viewModelScope.launch {
            if (oldName == null) {
                val order = if (tag.sortOrder < 0) dao.maxTagOrder() + 1 else tag.sortOrder
                dao.upsertTag(tag.copy(sortOrder = order))
            } else {
                if (oldName != tag.name) {
                    dao.deleteTag(oldName)
                    dao.taggedEntries().forEach { e ->
                        val renamed = MoneyTags.rename(e.tags, oldName, tag.name)
                        if (renamed != e.tags) dao.upsertEntry(e.copy(tags = renamed))
                    }
                }
                dao.upsertTag(tag)
            }
        }
    }

    /** Deletes a tag. Entries stay; they just lose the tag. */
    fun deleteTag(name: String) {
        viewModelScope.launch {
            dao.deleteTag(name)
            dao.taggedEntries().forEach { e ->
                val stripped = MoneyTags.remove(e.tags, name)
                if (stripped != e.tags) dao.upsertEntry(e.copy(tags = stripped))
            }
        }
    }

    /** Deletes every tag no entry carries; says how many went. */
    fun clearUnusedTags(onDone: (Int) -> Unit) {
        viewModelScope.launch {
            val used = MoneyTags.counts(dao.taggedEntries()).keys.map { it.lowercase() }.toSet()
            val unused = dao.allTags().filter { it.name.lowercase() !in used }
            unused.forEach { dao.deleteTag(it.name) }
            onDone(unused.size)
        }
    }

    /** Deletes an account. Its entries are kept but stop naming it. */
    fun deleteAccount(account: MoneyAccountEntity) {
        viewModelScope.launch {
            dao.clearAccountRef(account.id)
            dao.clearToAccountRef(account.id)
            dao.deleteAccount(account.id)
        }
    }

    suspend fun usesOfAccount(account: MoneyAccountEntity): Int = dao.usesOfAccount(account.id)

    /** Moves everything filed under one category to another, then leaves the first empty. */
    fun migrateCategory(from: MoneyCategoryEntity, to: MoneyCategoryEntity, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            dao.migrateEntryCategory(from.id, to.id)
            dao.migrateItemCategory(from.id, to.id)
            onDone()
        }
    }

    /** Writes a new order for the categories of one kind: [ordered] is the top-level list, sub-categories keep their own order. */
    fun reorderCategories(ordered: List<MoneyCategoryEntity>) {
        viewModelScope.launch {
            ordered.forEachIndexed { index, c -> if (c.sortOrder != index) dao.upsertCategory(c.copy(sortOrder = index)) }
        }
    }

    /** Deletes the categories of one kind that nothing uses (and have no used sub-categories); says how many went. */
    fun clearUnusedCategories(kind: Int, onDone: (Int) -> Unit) {
        viewModelScope.launch {
            val all = dao.allCategories().filter { it.kind == kind }
            val used = all.filter { dao.usesOfCategory(it.id) > 0 }.map { it.id }.toSet()
            val goes = MoneyCategories.unused(all, used)
            goes.forEach { dao.liftChildren(it.id); dao.deleteCategory(it.id) }
            onDone(goes.size)
        }
    }

    /** How many entries and saved items use a category (one that is used can be hidden but not deleted). */
    suspend fun usesOf(category: MoneyCategoryEntity): Int = dao.usesOfCategory(category.id)

    fun deleteEntry(entry: MoneyEntryEntity) {
        viewModelScope.launch { dao.deleteEntry(entry) }
    }

    /** Deletes a saved item. The entries it already made stay. */
    fun deleteItem(item: MoneyItemEntity) {
        viewModelScope.launch { dao.deleteItem(item.id) }
    }

    /** Deletes a category only when no entry or saved item uses it; otherwise hides it. Returns true when it was deleted. */
    fun deleteCategory(category: MoneyCategoryEntity, onDone: (deleted: Boolean) -> Unit = {}) {
        viewModelScope.launch {
            dao.liftChildren(category.id)
            if (dao.usesOfCategory(category.id) == 0) {
                dao.deleteCategory(category.id)
                onDone(true)
            } else {
                dao.upsertCategory(category.copy(archived = true))
                onDone(false)
            }
        }
    }

    /** Saves a category. A new one (sortOrder -1) goes to the end of its own list. */
    fun saveCategory(category: MoneyCategoryEntity, onSaved: (MoneyCategoryEntity) -> Unit = {}) {
        viewModelScope.launch {
            val placed = if (category.sortOrder < 0) {
                category.copy(sortOrder = dao.maxCategoryOrder(category.kind) + 1)
            } else {
                category
            }
            dao.upsertCategory(placed)
            onSaved(placed)
        }
    }

    /**
     * Saves a monthly or often item. A new monthly item is posted straight away if a charge
     * has already come due; a new often item can be logged once right now.
     */
    fun saveItem(item: MoneyItemEntity, logNow: Boolean) {
        viewModelScope.launch {
            val placed = if (item.sortOrder < 0) item.copy(sortOrder = dao.maxItemOrder() + 1) else item
            dao.upsertItem(placed)
            if (placed.type == MoneyItemEntity.MONTHLY) {
                runCatching { MoneyPoster.postDue(getApplication()) }
            } else if (logNow) {
                dao.upsertEntry(entryFor(placed, placed.amount))
            }
        }
    }

    fun setItemArchived(item: MoneyItemEntity, archived: Boolean) {
        viewModelScope.launch {
            dao.upsertItem(item.copy(archived = archived))
            if (!archived && item.type == MoneyItemEntity.MONTHLY) {
                runCatching { MoneyPoster.postDue(getApplication()) }
            }
        }
    }

    /** Logs an often item for today, at its saved amount unless another amount is given. */
    fun logItem(item: MoneyItemEntity, amount: Double = item.amount) {
        viewModelScope.launch { dao.upsertEntry(entryFor(item, amount)) }
    }

    private fun entryFor(item: MoneyItemEntity, amount: Double) = MoneyEntryEntity(
        id = MoneyStats.newId(),
        date = LocalDate.now().toString(),
        kind = item.kind,
        categoryId = item.categoryId,
        name = item.name,
        amount = amount,
        note = "",
        itemId = item.id,
        source = item.source,
        paidBy = item.paidBy,
        ledgerId = ledgerFlow.value,
    )
}
