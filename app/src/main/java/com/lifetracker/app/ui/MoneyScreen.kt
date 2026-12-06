package com.lifetracker.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lifetracker.app.R
import com.lifetracker.app.data.KIND_EXPENSE
import com.lifetracker.app.data.KIND_INCOME
import com.lifetracker.app.data.MoneyCategoryEntity
import com.lifetracker.app.data.KIND_TRANSFER
import com.lifetracker.app.data.MoneyAccountEntity
import com.lifetracker.app.data.MoneyEntryEntity
import com.lifetracker.app.data.MoneyRange
import com.lifetracker.app.data.MoneyItemEntity
import com.lifetracker.app.data.MoneyBudgets
import com.lifetracker.app.data.MoneyStats
import com.lifetracker.app.data.MoneyTags
import com.lifetracker.app.data.MoneyViews
import com.lifetracker.app.data.RangeMode
import com.lifetracker.app.data.SOURCE_OTHER
import com.lifetracker.app.data.SOURCE_UNSURE
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperDialog
import com.lifetracker.app.ui.theme.PaperFab
import com.lifetracker.app.ui.theme.PaperField
import com.lifetracker.app.ui.theme.PaperIconButton
import com.lifetracker.app.ui.theme.PaperPill
import com.lifetracker.app.ui.theme.Wobble
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private const val GREY = 0xFF738078L

internal fun List<MoneyCategoryEntity>.named(id: String): MoneyCategoryEntity =
    firstOrNull { it.id == id } ?: MoneyCategoryEntity(id, "Uncategorised", GREY, KIND_EXPENSE, Int.MAX_VALUE, true)

/** What the add flow is doing right now: which kind and type were chosen. */
private const val PAGE = 60

private data class Form(val kind: Int, val type: Int)

/** The Add screen: a new entry of [kind], or [entry] being changed. */
private data class Record(val entry: MoneyEntryEntity?, val kind: Int, val copy: Boolean = false, val date: LocalDate? = null)

@Composable
fun MoneyScreen(onExit: () -> Unit = {}, vm: MoneyViewModel = viewModel()) {
    val paper = LocalPaper.current
    val all by vm.allEntries.collectAsState()
    val start by vm.startingBalance.collectAsState()
    val categories by vm.categories.collectAsState()
    val items by vm.items.collectAsState()
    val currency by vm.currency.collectAsState()
    val ledgerId by vm.ledgerId.collectAsState()
    val ledgerName by vm.ledgerName.collectAsState()
    val ledgers by vm.ledgers.collectAsState()
    val mainLedgerName by vm.mainLedgerName.collectAsState()
    val mainCurrency by vm.mainCurrency.collectAsState()
    val mainStart by vm.mainStartingBalance.collectAsState()
    val everyEntry by vm.everyEntry.collectAsState()
    val accounts by vm.accounts.collectAsState()
    val columns by vm.columns.collectAsState()
    val tags by vm.tags.collectAsState()
    val budgets by vm.budgets.collectAsState()
    val showBudgetOnHome by vm.showBudgetOnHome.collectAsState()
    val monthStartDay by vm.monthStartDay.collectAsState()
    val recentSearches by vm.recentSearches.collectAsState()

    var chooser by remember { mutableStateOf(false) }
    var form by remember { mutableStateOf<Form?>(null) }
    var record by remember { mutableStateOf<Record?>(null) }
    var editItem by remember { mutableStateOf<MoneyItemEntity?>(null) }
    var editCategory by remember { mutableStateOf<MoneyCategoryEntity?>(null) }
    // Kind of a brand new category being made (from a button or from inside a window), if any.
    var newCategoryKind by remember { mutableStateOf<Int?>(null) }
    // A category made from inside an open window: that window selects it.
    var pickedCategoryId by remember { mutableStateOf<String?>(null) }
    var changeAmountFor by remember { mutableStateOf<MoneyItemEntity?>(null) }
    var entryToDelete by remember { mutableStateOf<MoneyEntryEntity?>(null) }
    var itemToDelete by remember { mutableStateOf<MoneyItemEntity?>(null) }
    var categoryToDelete by remember { mutableStateOf<MoneyCategoryEntity?>(null) }
    // The main category a brand new sub-category starts under ("" = top level).
    var newCategoryParent by remember { mutableStateOf("") }
    var showCurrency by remember { mutableStateOf(false) }
    var sortIndex by remember { mutableStateOf(0) }
    var categoryUses by remember { mutableStateOf<Int?>(null) }

    val editedCategory = editCategory
    LaunchedEffect(editedCategory?.id) {
        categoryUses = if (editedCategory == null) null else vm.usesOf(editedCategory)
    }

    val sort = MoneyStats.Sort.entries[sortIndex]
    val range by vm.range.collectAsState()
    val today = LocalDate.now()
    val inRange = remember(all, range, today) {
        val (low, high) = MoneyRange.bounds(range, today)
        all.filter { MoneyRange.contains(it.date, low, high) }
    }
    val totals = remember(inRange) { MoneyStats.totals(inRange) }
    val balance = MoneyStats.balance(if (range.mode == RangeMode.All) start else 0.0, totals)
    val knownPeople by vm.knownPeople.collectAsState()
    val people = remember(all, knownPeople) { MoneyStats.people(all, knownPeople) }
    val tagCounts = remember(all) { MoneyTags.counts(all) }
    val knownTags = remember(all, tags) {
        (tags.map { it.name } + tagCounts.entries.sortedByDescending { it.value }.map { it.key }).distinctBy { it.lowercase() }
    }
    val budgetOverview = remember(budgets, all, categories, monthStartDay) {
        MoneyBudgets.overview(budgets, all, categories, LocalDate.now(), monthStartDay)
    }
    val tagColors = remember(tags) { tags.associate { it.name.lowercase() to it.color } }
    val usedCategoryIds = remember(all, items) { (all.map { it.categoryId } + items.map { it.categoryId }).toSet() }
    fun money(v: Double) = MoneyStats.format(v, currency)

    // Which tab of the Money screen is open, and which page is pushed over it (0 = none, 2 = saved items, 3 = people,
    // 4 = category management, 5 = tags).
    var tab by rememberSaveable { mutableIntStateOf(BcTab.Home) }
    var sub by rememberSaveable { mutableIntStateOf(0) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    // 0 = every entry, 1 = only the ones still to decide, 2 = only the ones someone else paid.
    var flag by rememberSaveable { mutableIntStateOf(0) }
    // -1 = every kind, otherwise one of the KIND_ values.
    var kindFilter by rememberSaveable { mutableIntStateOf(-1) }
    // Only what this person gave you or what was spent out of their money ("" = everybody).
    var person by rememberSaveable { mutableStateOf("") }
    var jump by remember { mutableStateOf<MoneyJump?>(null) }
    var shownCount by remember { mutableIntStateOf(PAGE) }
    var showStart by remember { mutableStateOf(false) }
    var showRange by remember { mutableStateOf(false) }
    var showFilter by remember { mutableStateOf(false) }
    var batch by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    // Arriving from Stats with a category or place to look at.
    LaunchedEffect(tab) {
        if (tab == BcTab.Home) {
            MoneyJumps.take()?.let { jump = it; query = ""; flag = 0; kindFilter = -1; person = ""; showSearch = false; sub = 0 }
        }
    }
    LaunchedEffect(query, flag, kindFilter, jump, sortIndex, person, range) { shownCount = PAGE }

    // A person or a jump from Stats looks at everything they cover, whatever the time range is.
    val base = if (person.isNotEmpty() || jump != null) all else inRange
    val filtered = remember(base, categories, query, flag, kindFilter, jump, person) {
        base.filter { e ->
            (flag == 0 || (e.kind == KIND_EXPENSE && e.source == (if (flag == 1) SOURCE_UNSURE else SOURCE_OTHER))) &&
                (kindFilter == -1 || e.kind == kindFilter) &&
                (person.isEmpty() || MoneyStats.samePerson(e.person, person)) &&
                (jump?.matches(e) ?: true) &&
                (query.isBlank() || MoneyStats.matches(e, categories.named(e.categoryId).name, query))
        }
    }

    BackHandler(enabled = !(tab == BcTab.Home && sub == 0 && !batch)) {
        when {
            batch -> batch = false
            sub != 0 -> sub = 0
            else -> tab = BcTab.Home
        }
    }
    // Leaving Home on the system Back button hands control to the app.
    BackHandler(enabled = tab == BcTab.Home && sub == 0 && !batch, onBack = onExit)

    val activeItems = items.filter { !it.archived }
    val often = activeItems.filter { it.type == MoneyItemEntity.OFTEN }
    val monthly = activeItems.filter { it.type == MoneyItemEntity.MONTHLY }
    val stopped = items.filter { it.archived }

    Box(modifier = Modifier.fillMaxSize()) {
        when {
            sub == 2 -> LazyColumn(
                modifier = Modifier.fillMaxSize().statusBarsPadding(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item { SettingsTop("Saved", "Things that repeat, quick buttons and categories", { sub = 0 }) }
                item { PaperButton("Add something that repeats", { chooser = true }, style = PaperButtonStyle.Ghost, small = true) }
                item { MonoLabel("Every month") }
                items(monthly, key = { "m" + it.id }) { SavedItemRow(it, categories.named(it.categoryId), ::money) { editItem = it } }
                if (monthly.isEmpty()) item { Text("Nothing set to repeat yet.", fontSize = 12.sp, color = paper.ink2) }
                item { MonoLabel("Quick buttons") }
                items(often, key = { "o" + it.id }) { SavedItemRow(it, categories.named(it.categoryId), ::money) { editItem = it } }
                if (often.isEmpty()) item { Text("Save the things you log often, like a lassi or a bus ticket.", fontSize = 12.sp, color = paper.ink2) }
                if (stopped.isNotEmpty()) {
                    item { MonoLabel("Stopped or hidden") }
                    items(stopped, key = { "s" + it.id }) { SavedItemRow(it, categories.named(it.categoryId), ::money) { editItem = it } }
                }
                item { MonoLabel("Spending categories") }
                item { CategoryChips(KIND_EXPENSE, categories, onEdit = { editCategory = it }, onNew = { newCategoryKind = KIND_EXPENSE }) }
                item { MonoLabel("Income categories") }
                item { CategoryChips(KIND_INCOME, categories, onEdit = { editCategory = it }, onNew = { newCategoryKind = KIND_INCOME }) }
            }
            sub == 4 -> BcCategoriesScreen(
                categories = categories,
                entries = all,
                usedIds = usedCategoryIds,
                columns = columns,
                onBack = { sub = 0 },
                onNew = { kind, parent -> newCategoryParent = parent; newCategoryKind = kind },
                onEdit = { editCategory = it },
                onReorder = vm::reorderCategories,
                onMigrate = { from, to -> vm.migrateCategory(from, to) },
                onClearUnused = vm::clearUnusedCategories,
                onColumns = vm::setColumns,
            )
            sub == 5 -> BcTagsScreen(
                tags = tags,
                counts = tagCounts,
                onBack = { sub = 0 },
                onOpen = { name -> query = name; flag = 0; kindFilter = -1; person = ""; jump = null; showSearch = true; sub = 0; tab = BcTab.Home },
                onSave = { tag, old -> vm.saveTag(tag, old) },
                onDelete = vm::deleteTag,
                onClearUnused = vm::clearUnusedTags,
            )
            sub == 6 -> BcSearchScreen(
                entries = all,
                categories = categories,
                accounts = accounts,
                currency = currency,
                recent = recentSearches,
                onBack = { sub = 0 },
                onRemember = vm::rememberSearch,
                onClearRecent = vm::clearSearches,
                onEntry = { pickedCategoryId = null; record = Record(it, it.kind) },
                onCopy = { pickedCategoryId = null; record = Record(it.copy(id = MoneyStats.newId(), date = LocalDate.now().toString()), it.kind, copy = true) },
                onDelete = { entryToDelete = it },
                onDeleteMany = { list -> list.forEach(vm::deleteEntry) },
            )
            sub == 7 -> BcCalendarScreen(
                entries = all,
                categories = categories,
                accounts = accounts,
                currency = currency,
                onBack = { sub = 0 },
                onAdd = { day -> pickedCategoryId = null; record = Record(null, KIND_EXPENSE, date = day) },
                onEntry = { pickedCategoryId = null; record = Record(it, it.kind) },
                onCopy = { pickedCategoryId = null; record = Record(it.copy(id = MoneyStats.newId(), date = LocalDate.now().toString()), it.kind, copy = true) },
                onDelete = { entryToDelete = it },
            )
            sub == 9 -> BcLedgersScreen(
                rows = listOf(BcLedgerRow("", mainLedgerName, mainCurrency, mainStart)) + ledgers.map { BcLedgerRow(it.id, it.name, it.currency, it.startBalance) },
                currentId = ledgerId,
                entries = everyEntry,
                defaultCurrency = currency,
                onBack = { sub = 0 },
                onOpen = { id -> vm.switchLedger(id); sub = 0; tab = BcTab.Home },
                onAdd = { n, c, s -> vm.addLedger(n, c, s); sub = 0; tab = BcTab.Home },
                onEdit = vm::editLedger,
                onDelete = vm::deleteLedger,
            )
            sub == 8 -> BcBudgetScreen(
                overview = budgetOverview,
                currency = currency,
                categories = categories,
                budgets = budgets,
                showOnHome = showBudgetOnHome,
                startDay = monthStartDay,
                onBack = { sub = 0 },
                onSave = vm::saveBudget,
                onDelete = vm::deleteBudget,
                onShowOnHome = vm::setShowBudgetOnHome,
                onStartDay = vm::setMonthStartDay,
            )
            sub == 3 -> LazyColumn(
                modifier = Modifier.fillMaxSize().statusBarsPadding(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 40.dp),
            ) {
                item { SettingsTop("People", "Money you got from someone, and what is left of it", { sub = 0 }) }
                if (people.isEmpty()) {
                    item {
                        Text(
                            "Nobody yet. When you add money in, fill in \"Received from\". When you spend it, say whose money it came out of.",
                            fontSize = 14.sp, color = paper.ink2, modifier = Modifier.padding(top = 12.dp),
                        )
                    }
                }
                items(people, key = { "p" + it.name.lowercase() }) { p ->
                    PersonRow(p, ::money) { person = p.name; query = ""; flag = 0; kindFilter = -1; jump = null; showSearch = false; sub = 0; tab = BcTab.Home }
                }
            }
            tab == BcTab.Stats -> MoneyStatsScreen(
                onBack = { tab = BcTab.Home },
                onShowEntries = { tab = BcTab.Home },
                bottomPadding = BcNavClearance + 40.dp,
                onManageCategories = { sub = 4 },
            )
            tab == BcTab.Assets -> BcAssetsScreen(
                accounts = accounts, entries = everyEntry, currency = currency, onCreate = vm::saveAccount,
                onDelete = vm::deleteAccount, usesOf = vm::usesOfAccount,
            )
            tab == BcTab.Mine -> BcMineScreen(
                rangeLabel = MoneyRange.label(range),
                peopleCount = people.size,
                startingBalance = money(start),
                currency = currency,
                onBackToApp = onExit,
                onRange = { showRange = true },
                onPeople = { sub = 3 },
                onSaved = { sub = 2 },
                tagCount = tags.size,
                onCategories = { sub = 4 },
                onAccounts = { tab = BcTab.Assets },
                onTags = { sub = 5 },
                budgetLabel = budgetOverview.total?.let { "Left " + budgetMoney(it.remaining, currency) } ?: "Not set",
                onBudget = { sub = 8 },
                ledgerLabel = ledgerName,
                onLedgers = { sub = 9 },
                onStart = { showStart = true },
                onCurrency = { showCurrency = true },
            )
            else -> {
                val sorted = MoneyStats.sorted(filtered, sort)
                val page = sorted.take(shownCount)
                val chips = buildList<Pair<String, () -> Unit>> {
                    if (person.isNotEmpty()) add(person to { person = "" })
                    jump?.let { j ->
                        add(
                            listOfNotNull(
                                j.categoryId?.let { categories.named(it).name },
                                j.placeKey?.let { key -> all.firstOrNull { MoneyViews.placeKey(it.name) == key }?.name?.trim() },
                                j.label,
                            ).joinToString(" · ") to { jump = null },
                        )
                    }
                    if (kindFilter != -1) add(listOf("Expense", "Income", "Transfer")[kindFilter] to { kindFilter = -1 })
                    if (flag != 0) add((if (flag == 1) "To decide" else "Paid by others") to { flag = 0 })
                    if (query.isNotBlank()) add("\"" + query.trim() + "\"" to { query = "" })
                }
                BcHomeScreen(
                    data = BcHomeData(
                        currency = currency,
                        allTime = range.mode == RangeMode.All,
                        rangeLabel = MoneyRange.label(range),
                        balance = balance,
                        spent = totals.spent,
                        income = totals.income,
                        toDecide = totals.toDecide,
                        paidByOthers = totals.paidByOthers,
                        entries = page,
                        total = sorted.size,
                        older = sorted.size - page.size,
                        nothingLogged = all.isEmpty(),
                        categories = categories,
                        accounts = accounts,
                        grouped = sort != MoneyStats.Sort.Biggest,
                        chips = chips,
                        filterOn = chips.isNotEmpty() || sortIndex != 0,
                        searching = showSearch,
                        tagColors = tagColors,
                        budget = if (showBudgetOnHome) budgetOverview.total else null,
                        ledgerName = ledgerName,
                    ),
                    actions = BcHomeActions(
                        onRange = { showRange = true },
                        onStartingBalance = { showStart = true },
                        onSearch = { sub = 6 },
                        onCalendar = { sub = 7 },
                        onBudget = { sub = 8 },
                        onLedger = { sub = 9 },
                        onPeople = { sub = 3 },
                        onSaved = { sub = 2 },
                        onFilter = { showFilter = true },
                        onFlag = { flag = if (flag == it) 0 else it },
                        onEntry = { pickedCategoryId = null; record = Record(it, it.kind) },
                        onCopy = { pickedCategoryId = null; record = Record(it.copy(id = MoneyStats.newId(), date = LocalDate.now().toString()), it.kind, copy = true) },
                        onDelete = { entryToDelete = it },
                        onDeleteMany = { list -> list.forEach(vm::deleteEntry) },
                        onMore = { shownCount += PAGE },
                    ),
                    batch = batch,
                    onBatch = { batch = it },
                    listState = listState,
                    searchSlot = { PaperField(query, { query = it }, "Search", placeholder = "Name, category, note, person or amount", singleLine = true) },
                    quickSlot = {
                        if (often.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(often, key = { it.id }) { item ->
                                    QuickChip(
                                        text = (if (item.kind == KIND_INCOME) "+" else "") + item.name + " " + money(item.amount),
                                        dot = argbColor(categories.named(item.categoryId).color),
                                        onClick = { vm.logItem(item) },
                                        onLongClick = { changeAmountFor = item },
                                    )
                                }
                            }
                        }
                    },
                )
            }
        }
        if (sub == 0 && !batch) {
            BcPillNav(
                selected = tab,
                onSelect = { if (it == tab && it == BcTab.Home) scope.launch { listState.animateScrollToItem(0) } else tab = it },
                onRecord = { pickedCategoryId = null; record = Record(null, KIND_EXPENSE) },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    if (chooser) {
        AddMoneyChooser(
            onDismiss = { chooser = false },
            onChosen = { kind, type ->
                chooser = false
                pickedCategoryId = null
                if (type == ADD_ONCE) record = Record(null, kind) else form = Form(kind, type)
            },
        )
    }

    form?.let { f ->
        val close = { form = null; pickedCategoryId = null }
        MoneyItemWindow(
            initial = null,
            kind = f.kind,
            type = if (f.type == ADD_MONTHLY) MoneyItemEntity.MONTHLY else MoneyItemEntity.OFTEN,
            categories = categories,
            currency = currency,
            onNewCategory = { newCategoryKind = f.kind },
            onSave = { item, logNow -> vm.saveItem(item, logNow); close() },
            onDismiss = close,
            pickedCategoryId = pickedCategoryId,
        )
    }

    record?.let { r ->
        BcRecordScreen(
            initial = r.entry,
            startKind = r.kind,
            categories = categories,
            accounts = accounts,
            currency = currency,
            columns = columns,
            people = people.map { it.name },
            knownTags = knownTags,
            startPerson = person,
            pickedCategoryId = pickedCategoryId,
            onSave = { vm.addEntry(it) },
            onDismiss = { record = null; pickedCategoryId = null },
            isNew = r.entry == null || r.copy,
            onDelete = r.entry?.takeIf { !r.copy }?.let { e -> { entryToDelete = e } },
            onNewCategory = { newCategoryKind = it },
            onCreateAccount = vm::saveAccount,
            onColumns = vm::setColumns,
            onCurrency = { showCurrency = true },
            startDate = r.date,
        )
    }

    editItem?.let { item ->
        val close = { editItem = null; pickedCategoryId = null }
        MoneyItemWindow(
            initial = item,
            kind = item.kind,
            type = item.type,
            categories = categories,
            currency = currency,
            onNewCategory = { newCategoryKind = item.kind },
            onSave = { changed, _ -> vm.saveItem(changed, false); close() },
            onDismiss = close,
            onToggleArchived = { vm.setItemArchived(item, !item.archived); close() },
            onDelete = { itemToDelete = item },
            pickedCategoryId = pickedCategoryId,
        )
    }

    newCategoryKind?.let { kind ->
        MoneyCategoryWindow(
            initial = null,
            kind = kind,
            onSave = { made ->
                vm.saveCategory(made) { saved -> pickedCategoryId = saved.id }
                newCategoryKind = null
                newCategoryParent = ""
            },
            onDismiss = { newCategoryKind = null; newCategoryParent = "" },
            parents = categories.filter { it.kind == kind && it.parentId.isEmpty() && !it.archived },
            startParentId = newCategoryParent,
        )
    }

    editCategory?.let { category ->
        MoneyCategoryWindow(
            initial = category,
            kind = category.kind,
            onSave = { vm.saveCategory(it); editCategory = null },
            onDismiss = { editCategory = null },
            onToggleArchived = { vm.saveCategory(category.copy(archived = !category.archived)); editCategory = null },
            uses = categoryUses,
            onDelete = { categoryToDelete = category },
            parents = if (categories.any { it.parentId == category.id }) emptyList()
            else categories.filter { it.kind == category.kind && it.parentId.isEmpty() && !it.archived },
        )
    }

    changeAmountFor?.let { item ->
        LogAmountDialog(
            item = item,
            currency = currency,
            onLog = { vm.logItem(item, it); changeAmountFor = null },
            onDismiss = { changeAmountFor = null },
        )
    }

    entryToDelete?.let { entry ->
        PaperDialog(
            title = "Delete this entry?",
            onDismiss = { entryToDelete = null },
            confirmText = "Delete",
            confirmStyle = PaperButtonStyle.Danger,
            dismissText = "Keep",
            onConfirm = { vm.deleteEntry(entry); entryToDelete = null; record = null; pickedCategoryId = null },
        ) {
            Text(entry.name + " · " + money(entry.amount), color = paper.ink)
        }
    }

    itemToDelete?.let { item ->
        PaperDialog(
            title = "Delete this saved item?",
            onDismiss = { itemToDelete = null },
            confirmText = "Delete",
            confirmStyle = PaperButtonStyle.Danger,
            dismissText = "Keep",
            onConfirm = { vm.deleteItem(item); itemToDelete = null; editItem = null; pickedCategoryId = null },
        ) {
            Text(item.name + " · " + money(item.amount), color = paper.ink)
            Text("The entries it already made stay.", fontSize = 12.sp, color = paper.ink2)
        }
    }

    categoryToDelete?.let { category ->
        PaperDialog(
            title = "Delete this category?",
            onDismiss = { categoryToDelete = null },
            confirmText = "Delete",
            confirmStyle = PaperButtonStyle.Danger,
            dismissText = "Keep",
            onConfirm = { vm.deleteCategory(category); categoryToDelete = null; editCategory = null },
        ) {
            Text(category.name, color = paper.ink)
        }
    }

    if (showFilter) {
        BcFilterDialog(
            kind = kindFilter, flag = flag, person = person, sortIndex = sortIndex, people = people.map { it.name },
            onApply = { k, f, who, o -> kindFilter = k; flag = f; person = who; sortIndex = o; showFilter = false },
            onDismiss = { showFilter = false },
        )
    }

    if (showRange) {
        RangeDialog(
            current = range,
            onSave = { vm.setRange(it); showRange = false },
            onDismiss = { showRange = false },
        )
    }

    if (showStart) {
        StartingBalanceDialog(
            current = start,
            currency = currency,
            onSave = { vm.setStartingBalance(it); showStart = false },
            onDismiss = { showStart = false },
        )
    }

    if (showCurrency) {
        CurrencyDialog(
            current = currency,
            onSave = { vm.setCurrency(it); showCurrency = false },
            onDismiss = { showCurrency = false },
        )
    }
}

internal fun dayLabel(isoDate: String): String =
    runCatching { LocalDate.parse(isoDate).format(DateTimeFormatter.ofPattern("EEE d MMM")) }.getOrDefault(isoDate)

@Composable
internal fun MoneyStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        MonoLabel(label)
        Text(text = value, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = LocalPaper.current.ink)
    }
}

/** A pill you can tap and also press and hold. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QuickChip(text: String, dot: androidx.compose.ui.graphics.Color, onClick: () -> Unit, onLongClick: () -> Unit) {
    val paper = LocalPaper.current
    val shape = Wobble.Pill
    Row(
        modifier = Modifier
            .background(paper.surface, shape)
            .border(1.25.dp, paper.pen, shape)
            .clip(shape)
            .combinedClickable(role = Role.Button, onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(9.dp).background(dot, CircleShape))
        Text(text, color = paper.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
private fun EntryRow(
    entry: MoneyEntryEntity,
    category: MoneyCategoryEntity,
    accounts: List<MoneyAccountEntity>,
    format: (Double) -> String,
    showDate: Boolean,
    onClick: () -> Unit,
) {
    val paper = LocalPaper.current
    val income = entry.kind == KIND_INCOME
    val transfer = entry.kind == KIND_TRANSFER
    val tint = argbColor(category.color)
    fun accountName(id: String) = accounts.firstOrNull { it.id == id }?.name.orEmpty()
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MerchantBadge(entry.name, tint, 38.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(entry.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = paper.ink, maxLines = 1)
                val detail = listOfNotNull(
                    if (showDate) dayLabel(entry.date) else null,
                    if (transfer) "Transfer" else category.name,
                    if (transfer) listOf(accountName(entry.accountId), accountName(entry.toAccountId)).filter { it.isNotEmpty() }.joinToString(" → ").ifEmpty { null }
                    else accountName(entry.accountId).ifEmpty { null },
                    entry.tags.split(',').filter { it.isNotBlank() }.joinToString(" ") { "#" + it.trim() }.ifEmpty { null },
                    entry.person.takeIf { it.isNotBlank() }?.let { if (income) "from $it" else "$it's money" },
                    if (entry.kind == KIND_EXPENSE) MoneyStats.sourceNote(entry.source, entry.paidBy) else null,
                    MoneyViews.sourceTag(entry),
                    entry.note.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                Text(detail, fontSize = 12.sp, color = paper.ink2, maxLines = 1)
            }
            Text(
                text = (if (transfer) "" else if (income) "+" else "-") + format(entry.amount),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = if (transfer) paper.ink2 else if (income) paper.accent else paper.ink,
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(paper.pen.copy(alpha = 0.15f)))
    }
}

/** One line of the Money menu: a title, what it is set to, and a thin rule under it. */
@Composable
private fun MenuRow(title: String, value: String, onClick: () -> Unit) {
    val paper = LocalPaper.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, modifier = Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = paper.ink)
            if (value.isNotEmpty()) Text(value, fontSize = 13.sp, color = paper.ink2, maxLines = 1)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(paper.pen.copy(alpha = 0.15f)))
    }
}

@Composable
private fun PersonRow(p: MoneyStats.Person, format: (Double) -> String, onClick: () -> Unit) {
    val paper = LocalPaper.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MerchantBadge(p.name, paper.surface2, 38.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(p.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = paper.ink, maxLines = 1)
                Text("Got " + format(p.received) + " · spent " + format(p.spent), fontSize = 12.sp, color = paper.ink2)
            }
            Column(horizontalAlignment = Alignment.End) {
                MonoLabel("Left")
                Text(format(p.left), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (p.left < 0) paper.bad else paper.ink)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(paper.pen.copy(alpha = 0.15f)))
    }
}

@Composable
private fun SavedItemRow(
    item: MoneyItemEntity,
    category: MoneyCategoryEntity,
    format: (Double) -> String,
    onClick: () -> Unit,
) {
    val paper = LocalPaper.current
    val detail = if (item.type == MoneyItemEntity.MONTHLY) {
        val until = runCatching { LocalDate.parse(item.endDate) }.getOrNull()
            ?.let { " · until " + it.format(DateTimeFormatter.ofPattern("MMM yyyy")) }.orEmpty()
        "Every month on the ${MoneyStats.ordinal(item.chargeDay)}$until"
    } else {
        "Log again and again"
    }
    PaperCard(modifier = Modifier.fillMaxWidth(), padding = 12.dp, shadow = false, onClick = onClick) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconGlyph(icon = category.icon, tint = argbColor(category.color), size = 26.dp, fallback = category.name)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = paper.ink)
                val source = if (item.kind == KIND_EXPENSE) MoneyStats.sourceNote(item.source, item.paidBy) else null
                Text(
                    listOfNotNull(if (item.kind == KIND_INCOME) "Income" else "Expense", category.name, detail, source).joinToString(" · "),
                    fontSize = 12.sp, color = paper.ink2,
                )
            }
            Text(format(item.amount), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = paper.ink)
        }
    }
}

@Composable
private fun CategoryChips(
    kind: Int,
    categories: List<MoneyCategoryEntity>,
    onEdit: (MoneyCategoryEntity) -> Unit,
    onNew: () -> Unit,
) {
    ChipFlow {
        categories.filter { it.kind == kind }.forEach { c ->
            PaperPill(if (c.archived) c.name + " (hidden)" else c.name, false, { onEdit(c) }, dot = argbColor(c.color))
        }
        PaperPill("+ New", false, onNew)
    }
}
