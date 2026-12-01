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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lifetracker.app.R
import com.lifetracker.app.data.KIND_EXPENSE
import com.lifetracker.app.data.KIND_INCOME
import com.lifetracker.app.data.MoneyCategoryEntity
import com.lifetracker.app.data.MoneyEntryEntity
import com.lifetracker.app.data.MoneyItemEntity
import com.lifetracker.app.data.MoneyStats
import com.lifetracker.app.data.MoneyViews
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
    val totals = remember(all) { MoneyStats.totals(all) }
    val balance = MoneyStats.balance(start, totals)
    fun money(v: Double) = MoneyStats.format(v, currency)

    var showSaved by rememberSaveable { mutableStateOf(false) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    // 0 = every entry, 1 = only the ones still to decide, 2 = only the ones someone else paid.
    var flag by rememberSaveable { mutableIntStateOf(0) }
    var jump by remember { mutableStateOf<MoneyJump?>(null) }
    var shownCount by remember { mutableIntStateOf(PAGE) }
    var showStart by remember { mutableStateOf(false) }

    // Arriving from Stats → Money with a category or place to look at.
    LaunchedEffect(Unit) {
        MoneyJumps.take()?.let { jump = it; query = ""; flag = 0; showSearch = false }
    }
    LaunchedEffect(query, flag, jump, sortIndex) { shownCount = PAGE }

    val filtered = remember(all, categories, query, flag, jump) {
        all.filter { e ->
            (flag == 0 || (e.kind == KIND_EXPENSE && e.source == (if (flag == 1) SOURCE_UNSURE else SOURCE_OTHER))) &&
                (jump?.matches(e) ?: true) &&
                (query.isBlank() || MoneyStats.matches(e, categories.named(e.categoryId).name, query))
        }
    }
    val filtering = query.isNotBlank() || flag != 0 || jump != null

    val activeItems = items.filter { !it.archived }
    val often = activeItems.filter { it.type == MoneyItemEntity.OFTEN }
    val monthly = activeItems.filter { it.type == MoneyItemEntity.MONTHLY }
    val stopped = items.filter { it.archived }

    Box(modifier = Modifier.fillMaxSize()) {
        if (showSaved) {
            BackHandler { showSaved = false }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item { SettingsTop("Saved", "Things that repeat, quick buttons and categories", { showSaved = false }) }
                item { MonoLabel("Every month") }
                items(monthly, key = { "m" + it.id }) { SavedItemRow(it, categories.named(it.categoryId), ::money) { editItem = it } }
                if (monthly.isEmpty()) item { Text("Nothing set to repeat yet. Tap Add and choose every month.", fontSize = 12.sp, color = paper.ink2) }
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
                item {
                    PaperButton("Currency: $currency (change)", { showCurrency = true }, style = PaperButtonStyle.Ghost, small = true)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item {
                    ScreenHeader(
                        label = "Money", badge = "Saved on this phone", title = "Money",
                        trailing = {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PaperIconButton(R.drawable.ic_p_search, "Search", { showSearch = !showSearch; if (!showSearch) query = "" })
                                PaperIconButton(R.drawable.ic_p_stats, "Stats by day, week, month or year", onOpenStats)
                                PaperIconButton(R.drawable.ic_p_list, "Saved items and categories", { showSaved = true })
                            }
                        },
                    )
                }
                item(key = "balance") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.clickable { showStart = true }) {
                            MonoLabel("Total balance")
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

                if (often.isNotEmpty()) {
                    item(key = "quick") {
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
                }

                if (showSearch) {
                    item(key = "search") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            PaperField(query, { query = it }, "Search", placeholder = "Name, category, note or amount", singleLine = true)
                            ChipFlow {
                                MoneyStats.Sort.entries.forEachIndexed { i, s -> PaperPill(s.label, sortIndex == i, { sortIndex = i }) }
                            }
                        }
                    }
                }
                jump?.let { j ->
                    item(key = "jump") {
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
                if (all.isEmpty()) {
                    item {
                        Text(
                            "Nothing logged yet. Tap Add to record money out or in.",
                            fontSize = 14.sp, color = paper.ink2,
                        )
                    }
                } else if (filtered.isEmpty()) {
                    item { Text("Nothing matches. Clear the search or a filter.", color = paper.ink2) }
                } else {
                    if (filtering) {
                        item(key = "count") {
                            val t = MoneyStats.totals(filtered)
                            Text(
                                "${filtered.size} ${if (filtered.size == 1) "entry" else "entries"} · spent ${money(t.spent)}" +
                                    if (t.income > 0) " · in ${money(t.income)}" else "",
                                fontSize = 12.sp, color = paper.ink2,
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
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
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
                            PaperButton("Show older (${sorted.size - page.size} more)", { shownCount += PAGE }, style = PaperButtonStyle.Ghost, small = true)
                        }
                    }
                }
            }
        }

        PaperFab(
            text = "Add",
            icon = R.drawable.ic_p_plus,
            onClick = { chooser = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
        )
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
    PaperCard(modifier = Modifier.fillMaxWidth(), padding = 12.dp, shadow = false, onClick = onClick) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            MerchantBadge(entry.name, tint, 40.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(entry.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = paper.ink, maxLines = 1)
                val detail = listOfNotNull(
                    if (showDate) dayLabel(entry.date) else null,
                    category.name,
                    if (entry.kind == KIND_EXPENSE) MoneyStats.sourceNote(entry.source, entry.paidBy) else null,
                    MoneyViews.sourceTag(entry),
                    entry.note.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
                Text(detail, fontSize = 12.sp, color = paper.ink2, maxLines = 2)
            }
            Text(
                text = (if (income) "+" else "-") + format(entry.amount),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = if (income) paper.accent else paper.ink,
            )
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
