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
import com.lifetracker.app.data.MoneyEntryEntity
import com.lifetracker.app.data.MoneyRange
import com.lifetracker.app.data.MoneyItemEntity
import com.lifetracker.app.data.MoneyStats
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

@Composable
fun MoneyScreen(onOpenStats: () -> Unit = {}, vm: MoneyViewModel = viewModel()) {
    val paper = LocalPaper.current
    val all by vm.allEntries.collectAsState()
    val start by vm.startingBalance.collectAsState()
    val categories by vm.categories.collectAsState()
    val items by vm.items.collectAsState()
    val currency by vm.currency.collectAsState()

    var chooser by remember { mutableStateOf(false) }
    var form by remember { mutableStateOf<Form?>(null) }
    var editEntry by remember { mutableStateOf<MoneyEntryEntity?>(null) }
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
    val people = remember(all) { MoneyStats.people(all) }
    fun money(v: Double) = MoneyStats.format(v, currency)

    // 0 = the list, 1 = the menu, 2 = saved items and categories, 3 = people.
    var view by rememberSaveable { mutableIntStateOf(0) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    // 0 = every entry, 1 = only the ones still to decide, 2 = only the ones someone else paid.
    var flag by rememberSaveable { mutableIntStateOf(0) }
    // Only what this person gave you or what was spent out of their money ("" = everybody).
    var person by rememberSaveable { mutableStateOf("") }
    var jump by remember { mutableStateOf<MoneyJump?>(null) }
    var shownCount by remember { mutableIntStateOf(PAGE) }
    var showStart by remember { mutableStateOf(false) }
    var showRange by remember { mutableStateOf(false) }

    // Arriving from Stats → Money with a category or place to look at.
    LaunchedEffect(Unit) {
        MoneyJumps.take()?.let { jump = it; query = ""; flag = 0; person = ""; showSearch = false; view = 0 }
    }
    LaunchedEffect(query, flag, jump, sortIndex, person, range) { shownCount = PAGE }

    // A person or a jump from Stats looks at everything they cover, whatever the time range is.
    val base = if (person.isNotEmpty() || jump != null) all else inRange
    val filtered = remember(base, categories, query, flag, jump, person) {
        base.filter { e ->
            (flag == 0 || (e.kind == KIND_EXPENSE && e.source == (if (flag == 1) SOURCE_UNSURE else SOURCE_OTHER))) &&
                (person.isEmpty() || MoneyStats.samePerson(e.person, person)) &&
                (jump?.matches(e) ?: true) &&
                (query.isBlank() || MoneyStats.matches(e, categories.named(e.categoryId).name, query))
        }
    }
    val filtering = query.isNotBlank() || flag != 0 || jump != null || person.isNotEmpty()

    fun quickAdd(kind: Int, amount: Double, what: String) {
        val category = categories.firstOrNull { it.id == MoneyStats.lastCategoryFor(all, what, kind) && !it.archived }
            ?: categories.firstOrNull { it.kind == kind && !it.archived }
        if (category == null) {
            form = Form(kind, ADD_ONCE)
            return
        }
        vm.addEntry(
            MoneyEntryEntity(
                id = MoneyStats.newId(), date = LocalDate.now().toString(), kind = kind, categoryId = category.id,
                name = what.ifEmpty { category.name }, amount = amount, note = "", itemId = "", person = person,
            ),
        )
    }

    BackHandler(enabled = view != 0) { view = if (view == 1) 0 else 1 }

    val activeItems = items.filter { !it.archived }
    val often = activeItems.filter { it.type == MoneyItemEntity.OFTEN }
    val monthly = activeItems.filter { it.type == MoneyItemEntity.MONTHLY }
    val stopped = items.filter { it.archived }

    Box(modifier = Modifier.fillMaxSize()) {
        when (view) {
            1 -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 40.dp),
            ) {
                item { SettingsTop("Money", "Time range, people and more", { view = 0 }) }
                item { MenuRow("Time range", MoneyRange.label(range)) { showRange = true } }
                item { MenuRow("People", if (people.isEmpty()) "Nobody yet" else "${people.size}") { view = 3 } }
                item { MenuRow("Stats by day, week, month or year", "") { onOpenStats() } }
                item { MenuRow("Saved items and categories", "") { view = 2 } }
                item { MenuRow("Search", "") { showSearch = true; view = 0 } }
                item { MenuRow("Money I started with", money(start)) { showStart = true } }
                item { MenuRow("Currency", currency) { showCurrency = true } }
            }
            2 -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item { SettingsTop("Saved", "Things that repeat, quick buttons and categories", { view = 1 }) }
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
            3 -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 40.dp),
            ) {
                item { SettingsTop("People", "Money you got from someone, and what is left of it", { view = 1 }) }
                if (people.isEmpty()) {
                    item {
                        Text(
                            "Nobody yet. When you add money in, fill in \"Received from\". When you spend it, say whose money it came out of.",
                            fontSize = 14.sp, color = paper.ink2, modifier = Modifier.padding(top = 12.dp),
                        )
                    }
                }
                items(people, key = { "p" + it.name.lowercase() }) { p ->
                    PersonRow(p, ::money) { person = p.name; query = ""; flag = 0; jump = null; showSearch = false; view = 0 }
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 200.dp),
                ) {
                    item(key = "head") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Money", modifier = Modifier.weight(1f), fontSize = 38.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, color = paper.ink)
                            PaperIconButton(R.drawable.ic_p_list, "Menu", { view = 1 })
                        }
                    }
                    item(key = "balance") {
                        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
                            Column(modifier = Modifier.clickable { if (range.mode == RangeMode.All) showStart = true else showRange = true }) {
                                MonoLabel(if (range.mode == RangeMode.All) "Total balance" else "Balance · " + MoneyRange.label(range))
                                Text(
                                    money(balance), fontSize = 48.sp, fontWeight = FontWeight.Bold,
                                    color = if (balance < 0) paper.bad else paper.ink, modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                            Row(modifier = Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                MoneyStat("Total spent", money(totals.spent), Modifier.weight(1f))
                                MoneyStat("Total in", money(totals.income), Modifier.weight(1f))
                            }
                        }
                    }
                    if (totals.toDecide > 0 || totals.paidByOthers > 0) {
                        item(key = "flags") {
                            Box(Modifier.padding(bottom = 14.dp)) {
                                ChipFlow {
                                    if (totals.toDecide > 0) {
                                        PaperPill("To decide " + money(totals.toDecide), flag == 1, { flag = if (flag == 1) 0 else 1 })
                                    }
                                    if (totals.paidByOthers > 0) {
                                        PaperPill("Paid by others " + money(totals.paidByOthers), flag == 2, { flag = if (flag == 2) 0 else 2 })
                                    }
                                }
                            }
                        }
                    }
                    if (often.isNotEmpty()) {
                        item(key = "quick") {
                            LazyRow(modifier = Modifier.padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    }
                    if (person.isNotEmpty()) {
                        item(key = "person") {
                            val p = people.firstOrNull { MoneyStats.samePerson(it.name, person) }
                            Column(modifier = Modifier.padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                ChipFlow { PaperPill((p?.name ?: person) + "  ✕", true, { person = "" }) }
                                if (p != null) {
                                    Text(
                                        "Got " + money(p.received) + " · spent " + money(p.spent) + " · left " + money(p.left) + " (all time)",
                                        fontSize = 13.sp, color = paper.ink,
                                    )
                                }
                                Text("New entries from the bar below are marked " + person + ".", fontSize = 12.sp, color = paper.ink2)
                            }
                        }
                    }
                    if (showSearch) {
                        item(key = "search") {
                            Column(modifier = Modifier.padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                PaperField(query, { query = it }, "Search", placeholder = "Name, category, note, person or amount", singleLine = true)
                                ChipFlow {
                                    MoneyStats.Sort.entries.forEachIndexed { i, s -> PaperPill(s.label, sortIndex == i, { sortIndex = i }) }
                                }
                            }
                        }
                    }
                    jump?.let { j ->
                        item(key = "jump") {
                            Box(Modifier.padding(bottom = 14.dp)) {
                                ChipFlow {
                                    PaperPill(
                                        listOfNotNull(
                                            j.categoryId?.let { categories.named(it).name },
                                            j.placeKey?.let { key -> all.firstOrNull { MoneyViews.placeKey(it.name) == key }?.name?.trim() },
                                            j.label,
                                        ).joinToString(" · ") + "  ✕",
                                        true, { jump = null },
                                    )
                                }
                            }
                        }
                    }
                    if (all.isEmpty()) {
                        item { Text("Nothing logged yet. Type an amount below and tap Out or In.", fontSize = 14.sp, color = paper.ink2) }
                    } else if (filtered.isEmpty()) {
                        item { Text(if (filtering) "Nothing matches. Clear the search or a filter." else "Nothing in " + MoneyRange.label(range).lowercase() + ".", color = paper.ink2) }
                    } else {
                        if (filtering && person.isEmpty()) {
                            item(key = "count") {
                                val t = MoneyStats.totals(filtered)
                                Text(
                                    "${filtered.size} ${if (filtered.size == 1) "entry" else "entries"} · spent ${money(t.spent)}" +
                                        if (t.income > 0) " · in ${money(t.income)}" else "",
                                    fontSize = 12.sp, color = paper.ink2, modifier = Modifier.padding(bottom = 6.dp),
                                )
                            }
                        }
                        val sorted = MoneyStats.sorted(filtered, sort)
                        val page = sorted.take(shownCount)
                        if (sort == MoneyStats.Sort.Biggest) {
                            items(page, key = { "e" + it.id }) { entry ->
                                EntryRow(entry, categories.named(entry.categoryId), ::money, showDate = true) { editEntry = entry }
                            }
                        } else {
                            page.groupBy { it.date }.forEach { (date, dayEntries) ->
                                item(key = "d$date") {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 2.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        MonoLabel(dayLabel(date))
                                        Text(money(MoneyStats.totals(dayEntries).spent), fontSize = 12.sp, color = paper.ink2)
                                    }
                                }
                                items(dayEntries, key = { "e" + it.id }) { entry ->
                                    EntryRow(entry, categories.named(entry.categoryId), ::money, showDate = false) { editEntry = entry }
                                }
                            }
                        }
                        if (sorted.size > page.size) {
                            item(key = "older") {
                                Box(Modifier.padding(top = 14.dp)) {
                                    PaperButton("Show older (${sorted.size - page.size} more)", { shownCount += PAGE }, style = PaperButtonStyle.Ghost, small = true)
                                }
                            }
                        }
                    }
                }
                QuickAddBar(
                    currency = currency,
                    onSave = ::quickAdd,
                    onMore = { chooser = true },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }

    if (chooser) {
        AddMoneyChooser(
            onDismiss = { chooser = false },
            onChosen = { kind, type ->
                chooser = false
                pickedCategoryId = null
                form = Form(kind, type)
            },
        )
    }

    form?.let { f ->
        val close = { form = null; pickedCategoryId = null }
        if (f.type == ADD_ONCE) {
            MoneyEntryWindow(
                initial = null,
                kind = f.kind,
                categories = categories,
                currency = currency,
                onNewCategory = { newCategoryKind = f.kind },
                onSave = { vm.addEntry(it); close() },
                onDismiss = close,
                pickedCategoryId = pickedCategoryId,
                people = people.map { it.name },
            )
        } else {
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
    }

    editEntry?.let { entry ->
        val close = { editEntry = null; pickedCategoryId = null }
        MoneyEntryWindow(
            initial = entry,
            kind = entry.kind,
            categories = categories,
            currency = currency,
            onNewCategory = { newCategoryKind = entry.kind },
            onSave = { vm.addEntry(it); close() },
            onDismiss = close,
            onDelete = { entryToDelete = entry },
            pickedCategoryId = pickedCategoryId,
            people = people.map { it.name },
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
            },
            onDismiss = { newCategoryKind = null },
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
            onConfirm = { vm.deleteEntry(entry); entryToDelete = null; editEntry = null; pickedCategoryId = null },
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
    format: (Double) -> String,
    showDate: Boolean,
    onClick: () -> Unit,
) {
    val paper = LocalPaper.current
    val income = entry.kind == KIND_INCOME
    val tint = argbColor(category.color)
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
                    category.name,
                    entry.person.takeIf { it.isNotBlank() }?.let { if (income) "from $it" else "$it's money" },
                    if (entry.kind == KIND_EXPENSE) MoneyStats.sourceNote(entry.source, entry.paidBy) else null,
                    MoneyViews.sourceTag(entry),
                    entry.note.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                Text(detail, fontSize = 12.sp, color = paper.ink2, maxLines = 1)
            }
            Text(
                text = (if (income) "+" else "-") + format(entry.amount),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = if (income) paper.accent else paper.ink,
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

/**
 * The bar at the bottom: type an amount and what it was for, then tap Out (spent) or In (received).
 * The category is the one you used last time for the same words. "More" opens the full add flow.
 */
@Composable
private fun QuickAddBar(
    currency: String,
    onSave: (kind: Int, amount: Double, what: String) -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val paper = LocalPaper.current
    var amount by remember { mutableStateOf("") }
    var what by remember { mutableStateOf("") }
    val value = MoneyStats.parseAmount(amount)
    fun save(kind: Int) {
        if (value == null) return
        onSave(kind, value, what.trim())
        amount = ""
        what = ""
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(paper.surface)
            .border(1.dp, paper.pen.copy(alpha = 0.4f))
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperField(
                amount, { amount = it }, "Amount ($currency)",
                modifier = Modifier.weight(0.4f), singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            PaperField(what, { what = it }, "What for", modifier = Modifier.weight(0.6f), singleLine = true)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperButton("Out", { save(KIND_EXPENSE) }, modifier = Modifier.weight(1f))
            PaperButton("In", { save(KIND_INCOME) }, style = PaperButtonStyle.Ghost, modifier = Modifier.weight(1f))
            PaperButton("More", onMore, style = PaperButtonStyle.Ghost, modifier = Modifier.weight(1f))
        }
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
