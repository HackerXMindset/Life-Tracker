package com.lifetracker.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.R
import com.lifetracker.app.data.BudgetUsage
import com.lifetracker.app.data.KIND_EXPENSE
import com.lifetracker.app.data.KIND_INCOME
import com.lifetracker.app.data.KIND_TRANSFER
import com.lifetracker.app.data.MoneyAccountEntity
import com.lifetracker.app.data.MoneyCategoryEntity
import com.lifetracker.app.data.MoneyEntryEntity
import com.lifetracker.app.data.MoneyStats
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperDialog
import com.lifetracker.app.ui.theme.PaperPill
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private const val HIDDEN = "••••"

/** What the Home screen needs from the Money screen. Everything is already filtered and sorted. */
internal class BcHomeData(
    val currency: String,
    val allTime: Boolean,
    val rangeLabel: String,
    val balance: Double,
    val spent: Double,
    val income: Double,
    /** Spent but not decided yet, and spent by someone else: two small buttons under the numbers. */
    val toDecide: Double,
    val paidByOthers: Double,
    /** What is shown now (one page of it). */
    val entries: List<MoneyEntryEntity>,
    /** How many entries match in all. */
    val total: Int,
    /** Entries left behind "Show older". */
    val older: Int,
    /** True when there is nothing logged at all (as opposed to nothing matching). */
    val nothingLogged: Boolean,
    val categories: List<MoneyCategoryEntity>,
    val accounts: List<MoneyAccountEntity>,
    /** Group by day, or one flat list (when sorted by biggest). */
    val grouped: Boolean,
    /** Filters that are on, each removable. */
    val chips: List<Pair<String, () -> Unit>>,
    val filterOn: Boolean,
    /** Which of [searchSlot] is open. */
    val searching: Boolean,
    /** The colour of each tag you made, by lower-case name. */
    val tagColors: Map<String, Long> = emptyMap(),
    /** The month's total budget and how it is going, or null when there is none (or it is switched off). */
    val budget: BudgetUsage? = null,
    /** The name of the open money book. */
    val ledgerName: String = "",
)

internal class BcHomeActions(
    val onRange: () -> Unit,
    val onStartingBalance: () -> Unit,
    val onSearch: () -> Unit,
    val onPeople: () -> Unit,
    val onSaved: () -> Unit,
    val onFilter: () -> Unit,
    val onFlag: (Int) -> Unit,
    val onEntry: (MoneyEntryEntity) -> Unit,
    val onCopy: (MoneyEntryEntity) -> Unit,
    val onDelete: (MoneyEntryEntity) -> Unit,
    val onDeleteMany: (List<MoneyEntryEntity>) -> Unit,
    val onMore: () -> Unit,
    val onCalendar: () -> Unit = {},
    val onBudget: () -> Unit = {},
    val onLedger: () -> Unit = {},
)

/**
 * BeeCount's Home: a header, the summary card and the "All transactions" card that runs down behind the floating bar.
 * [batch] is kept by the caller so it can swap the bar for the batch actions.
 */
@Composable
internal fun BcHomeScreen(
    data: BcHomeData,
    actions: BcHomeActions,
    batch: Boolean,
    onBatch: (Boolean) -> Unit,
    listState: LazyListState,
    searchSlot: @Composable () -> Unit,
    quickSlot: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalPaper.current
    var hidden by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var askDelete by remember { mutableStateOf(false) }
    val inset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            BcHomeHeader(actions)
            BcSummaryCard(data, hidden, { hidden = !hidden }, actions)
            Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(start = 17.dp, top = 5.dp, end = 17.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 22.dp))
                        .background(p.surface)
                        .padding(start = 15.dp, top = 4.dp, end = 15.dp),
                ) {
                    BcStreamHeader(
                        data = data, batch = batch, selectedCount = selected.size,
                        allSelected = selected.size == data.entries.size && data.entries.isNotEmpty(),
                        onFilter = actions.onFilter,
                        onCalendar = actions.onCalendar,
                        onBatch = { selected = emptySet(); onBatch(!batch) },
                        onSelectAll = { selected = if (selected.size == data.entries.size) emptySet() else data.entries.map { it.id }.toSet() },
                        onInvert = { selected = data.entries.map { it.id }.toSet() - selected },
                    )
                    if (data.searching) Box(Modifier.padding(vertical = 8.dp)) { searchSlot() }
                    if (!batch) Box(Modifier.padding(top = 8.dp)) { quickSlot() }
                    if (data.chips.isNotEmpty()) {
                        Box(Modifier.padding(top = 8.dp)) {
                            ChipFlow { data.chips.forEach { (text, clear) -> PaperPill("$text  ✕", true, clear) } }
                        }
                    }
                    BcJournal(
                        data = data, actions = actions, batch = batch, selected = selected,
                        onToggle = { id -> selected = if (id in selected) selected - id else selected + id },
                        hidden = hidden, listState = listState,
                        bottom = BcNavClearance + inset + 16.dp,
                    )
                }
            }
        }
        if (batch) {
            BcBatchBar(
                count = selected.size,
                onDelete = { askDelete = true },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    if (askDelete) {
        PaperDialog(
            title = "Confirm Delete",
            onDismiss = { askDelete = false },
            confirmText = "Delete",
            confirmStyle = PaperButtonStyle.Danger,
            onConfirm = {
                actions.onDeleteMany(data.entries.filter { it.id in selected })
                selected = emptySet()
                askDelete = false
                onBatch(false)
            },
        ) {
            Text(
                "Are you sure you want to delete the selected ${selected.size} transactions? This action cannot be undone.",
                fontSize = 13.sp, color = p.ink2,
            )
        }
    }
}

@Composable
private fun BcHomeHeader(actions: BcHomeActions) {
    val p = LocalPaper.current
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().height(64.dp).padding(start = 17.dp, end = 17.dp, top = 6.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Money", modifier = Modifier.weight(1f), fontSize = 23.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
        Box(
            modifier = Modifier.size(44.dp).clip(RoundedCornerShape(13.dp)).clickable(role = Role.Button, onClick = actions.onSearch),
            contentAlignment = Alignment.Center,
        ) { PaperIcon(R.drawable.lc_search, size = 21.dp, tint = p.ink) }
        Box {
            Box(
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(13.dp)).clickable(role = Role.Button) { menu = true },
                contentAlignment = Alignment.Center,
            ) { PaperIcon(R.drawable.lc_ellipsis, size = 20.dp, tint = p.ink) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, modifier = Modifier.background(p.surface)) {
                BcMenuItem(R.drawable.lc_calendar_days, "Calendar") { menu = false; actions.onCalendar() }
                BcMenuItem(R.drawable.lc_target, "Budget") { menu = false; actions.onBudget() }
                BcMenuItem(R.drawable.lc_calendar_range, "Time range") { menu = false; actions.onRange() }
                BcMenuItem(R.drawable.lc_users, "People") { menu = false; actions.onPeople() }
                BcMenuItem(R.drawable.lc_repeat, "Saved items and categories") { menu = false; actions.onSaved() }
            }
        }
    }
}

@Composable
internal fun BcMenuItem(icon: Int, label: String, onClick: () -> Unit) {
    val p = LocalPaper.current
    DropdownMenuItem(
        text = { Text(label, fontSize = 13.sp, color = p.ink) },
        leadingIcon = { PaperIcon(icon, size = 20.dp, tint = p.ink) },
        onClick = onClick,
        modifier = Modifier.heightIn(min = 44.dp),
    )
}

/** The big card: the period, the balance, and what went out and came in. */
@Composable
private fun BcSummaryCard(data: BcHomeData, hidden: Boolean, onEye: () -> Unit, actions: BcHomeActions) {
    val p = LocalPaper.current
    fun amount(v: Double) = if (hidden) HIDDEN else MoneyStats.twoDecimals(v, data.currency)
    Column(
        modifier = Modifier
            .padding(horizontal = 17.dp)
            .fillMaxWidth()
            .clip(BcCardShape)
            .background(p.surface)
            .padding(horizontal = 18.dp, vertical = 17.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth().heightIn(min = 27.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = actions.onRange),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(data.rangeLabel, fontSize = 13.sp, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                PaperIcon(R.drawable.lc_chevron_down, size = 14.dp, tint = p.ink)
            }
            Row(
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = actions.onLedger).padding(start = 8.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    (if (data.ledgerName.isEmpty()) "" else data.ledgerName + " · ") + data.currency,
                    fontSize = 11.sp, color = p.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 150.dp),
                )
                PaperIcon(R.drawable.lc_chevron_down, size = 12.dp, tint = p.ink2)
            }
        }
        Spacer(Modifier.height(13.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (data.allTime) "Total balance" else "Balance", fontSize = 12.sp, color = p.ink2)
            Box(
                modifier = Modifier.size(width = 30.dp, height = 26.dp).clickable(role = Role.Button, onClick = onEye),
                contentAlignment = Alignment.Center,
            ) { PaperIcon(if (hidden) R.drawable.lc_eye_off else R.drawable.lc_eye, size = 14.dp, tint = p.ink2) }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (hidden) androidx.compose.ui.text.AnnotatedString(HIDDEN) else buildAnnotatedString {
                withStyle(SpanStyle(fontSize = 21.6.sp, fontWeight = FontWeight.Normal)) {
                    append((if (data.balance < 0) "-" else "") + data.currency + " ")
                }
                append(MoneyStats.twoDecimals(data.balance, data.currency))
            },
            fontSize = 36.sp, fontWeight = FontWeight.SemiBold, lineHeight = 47.sp, maxLines = 1, softWrap = false,
            color = if (data.balance < 0) p.bad else p.ink,
            modifier = Modifier.clickable { if (data.allTime) actions.onStartingBalance() else actions.onRange() },
        )
        Spacer(Modifier.height(17.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Total spent", fontSize = 11.sp, color = p.ink2, lineHeight = 16.sp)
                Text(amount(data.spent), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.ink, lineHeight = 22.sp)
            }
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Total in", fontSize = 11.sp, color = p.ink2, lineHeight = 16.sp)
                Text(amount(data.income), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.ink, lineHeight = 22.sp)
            }
        }
        if (data.toDecide > 0 || data.paidByOthers > 0) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (data.toDecide > 0) BcTextChip("To decide " + MoneyStats.trimmed(data.toDecide, data.currency)) { actions.onFlag(1) }
                if (data.paidByOthers > 0) BcTextChip("Paid by others " + MoneyStats.trimmed(data.paidByOthers, data.currency)) { actions.onFlag(2) }
            }
        }
        if (data.budget != null) {
            Spacer(Modifier.height(15.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.Black.copy(alpha = 0.06f)))
            Spacer(Modifier.height(13.dp))
            BcBudgetStrip(data.budget, data.currency, hidden, actions.onBudget)
        }
    }
}

/** "All transactions", how many, and the filter and batch buttons. In batch mode it becomes the selection line. */
@Composable
private fun BcStreamHeader(
    data: BcHomeData,
    batch: Boolean,
    selectedCount: Int,
    allSelected: Boolean,
    onFilter: () -> Unit,
    onCalendar: () -> Unit,
    onBatch: () -> Unit,
    onSelectAll: () -> Unit,
    onInvert: () -> Unit,
) {
    val p = LocalPaper.current
    Column {
        if (batch) {
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("$selectedCount selected transactions", modifier = Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                    Box(
                        modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = onBatch),
                        contentAlignment = Alignment.Center,
                    ) { PaperIcon(R.drawable.lc_x, size = 20.dp, tint = p.ink) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BcTextChip(if (allSelected) "Deselect All" else "Select All", onSelectAll)
                    BcTextChip("Invert selection", onInvert)
                }
            }
        } else {
            Row(modifier = Modifier.fillMaxWidth().heightIn(min = 43.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("All transactions", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(8.dp))
                Text(data.total.toString(), fontSize = 11.sp, color = p.ink2, maxLines = 1, modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier.size(44.dp).clickable(role = Role.Button, onClick = onCalendar),
                    contentAlignment = Alignment.Center,
                ) { PaperIcon(R.drawable.lc_calendar_days, size = 17.dp, tint = p.ink) }
                Box(
                    modifier = Modifier.size(44.dp).clickable(role = Role.Button, onClick = onFilter),
                    contentAlignment = Alignment.Center,
                ) {
                    PaperIcon(R.drawable.lc_sliders_horizontal, size = 17.dp, tint = p.ink)
                    if (data.filterOn) Box(Modifier.align(Alignment.TopEnd).padding(10.dp).size(7.dp).background(p.sun, CircleShape))
                }
                Box(
                    modifier = Modifier.heightIn(min = 44.dp).clickable(role = Role.Button, onClick = onBatch).padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("Batch", fontSize = 11.sp, color = p.ink2) }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(p.line.copy(alpha = 0.5f)))
    }
}

@Composable
private fun BcTextChip(text: String, onClick: () -> Unit) {
    val p = LocalPaper.current
    Box(
        modifier = Modifier
            .heightIn(min = 34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(p.surface2)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, fontSize = 11.sp, color = p.ink2) }
}

@Composable
private fun BcJournal(
    data: BcHomeData,
    actions: BcHomeActions,
    batch: Boolean,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    hidden: Boolean,
    listState: LazyListState,
    bottom: androidx.compose.ui.unit.Dp,
) {
    val p = LocalPaper.current
    fun money(v: Double) = if (hidden) HIDDEN else MoneyStats.twoDecimals(v, data.currency)
    if (data.entries.isEmpty()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            PaperIcon(R.drawable.lc_receipt_text, size = 36.dp, tint = p.ink2)
            Spacer(Modifier.height(12.dp))
            Text(if (data.nothingLogged) "No records yet" else "Nothing matches", fontSize = 16.sp, color = p.ink)
            Spacer(Modifier.height(6.dp))
            Text(
                if (data.nothingLogged) "Tap the plus button at the bottom to add a record" else "Clear the search or a filter.",
                fontSize = 12.sp, color = p.ink2, textAlign = TextAlign.Center,
            )
        }
        return
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottom)) {
        val rows: List<Pair<String?, List<MoneyEntryEntity>>> =
            if (data.grouped) data.entries.groupBy { it.date }.map { (d, l) -> d to l } else listOf(null to data.entries)
        rows.forEachIndexed { index, (date, list) ->
            if (date != null) {
                item(key = "d$date") { BcDayHeader(date, list, data.currency, hidden, first = index == 0) }
            }
            list.forEachIndexed { i, entry ->
                item(key = "e" + entry.id) {
                    Column {
                        if (i > 0) BcRowDivider()
                        BcEntryRow(
                            entry = entry,
                            category = data.categories.named(entry.categoryId),
                            accounts = data.accounts,
                            tagColors = data.tagColors,
                            amountText = money(entry.amount),
                            showDate = !data.grouped,
                            batch = batch,
                            selected = entry.id in selected,
                            onClick = { if (batch) onToggle(entry.id) else actions.onEntry(entry) },
                            onCopy = { actions.onCopy(entry) },
                            onDelete = { actions.onDelete(entry) },
                        )
                    }
                }
            }
        }
        if (data.older > 0) {
            item(key = "older") {
                Box(Modifier.padding(top = 14.dp)) {
                    PaperButton("Show older (${data.older} more)", actions.onMore, style = PaperButtonStyle.Ghost, small = true)
                }
            }
        }
    }
}

@Composable
internal fun BcRowDivider() {
    Box(Modifier.fillMaxWidth().padding(start = 72.dp, end = 16.dp).height(1.dp).background(Color.Black.copy(alpha = 0.06f)))
}

@Composable
internal fun BcDayHeader(date: String, list: List<MoneyEntryEntity>, currency: String, hidden: Boolean, first: Boolean) {
    val p = LocalPaper.current
    val day = runCatching { LocalDate.parse(date) }.getOrNull()
    val totals = MoneyStats.totals(list)
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = if (first) 8.dp else 12.dp, bottom = 1.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
            Text(day?.format(DateTimeFormatter.ofPattern("EEEE")) ?: date, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
            Text(date, fontSize = 11.sp, color = p.ink2)
        }
        if (!hidden) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (totals.spent > 0) Text("Expense " + MoneyStats.trimmed(totals.spent, currency), fontSize = 11.sp, color = p.ink2)
                if (totals.income > 0) Text("Income " + MoneyStats.trimmed(totals.income, currency), fontSize = 11.sp, color = p.ink2)
            }
        }
    }
}

/** One entry: an icon box, the category (with the name in brackets), the amount, and a line of small details. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BcEntryRow(
    entry: MoneyEntryEntity,
    category: MoneyCategoryEntity,
    accounts: List<MoneyAccountEntity>,
    tagColors: Map<String, Long> = emptyMap(),
    amountText: String,
    showDate: Boolean,
    batch: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    val p = LocalPaper.current
    val income = entry.kind == KIND_INCOME
    val transfer = entry.kind == KIND_TRANSFER
    var menu by remember { mutableStateOf(false) }
    fun accountName(id: String) = accounts.firstOrNull { it.id == id }?.name.orEmpty()
    val title = if (transfer) "Transfer" else category.name
    val brackets = entry.name.trim().takeIf { it.isNotEmpty() && !it.equals(title, ignoreCase = true) }
    val tags = entry.tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (selected) p.sun.copy(alpha = 0.10f) else Color.Transparent)
                .combinedClickable(role = Role.Button, onClick = onClick, onLongClick = { if (!batch) menu = true })
                .heightIn(min = 65.dp)
                .padding(vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                if (batch) {
                    Checkbox(
                        checked = selected, onCheckedChange = { onClick() },
                        modifier = Modifier.size(20.dp),
                        colors = CheckboxDefaults.colors(checkedColor = p.sun, checkmarkColor = p.ink, uncheckedColor = p.ink2),
                    )
                } else {
                    Box(Modifier.size(34.dp).clip(RoundedCornerShape(12.dp)).background(p.surface2), contentAlignment = Alignment.Center) {
                        if (transfer) PaperIcon(R.drawable.lc_arrow_left_right, size = 19.dp, tint = p.ink)
                        else IconGlyph(category.icon, p.ink, 19.dp, fallback = category.name)
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        buildAnnotatedString {
                            append(title)
                            if (brackets != null) withStyle(SpanStyle(fontSize = 11.sp, color = p.ink2, fontWeight = FontWeight.Normal)) { append(" ($brackets)") }
                        },
                        modifier = Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = p.ink,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        (if (transfer) "" else if (income) "+" else "−") + amountText,
                        fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                        color = if (transfer) p.ink2 else if (income) p.accent else p.ink,
                        maxLines = 1,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val account = if (transfer) {
                        listOf(accountName(entry.accountId), accountName(entry.toAccountId)).filter { it.isNotEmpty() }.joinToString(" → ")
                    } else accountName(entry.accountId)
                    if (account.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            PaperIcon(if (transfer) R.drawable.lc_arrow_left_right else R.drawable.lc_wallet, size = 12.dp, tint = p.ink2)
                            Text(account, fontSize = 10.5.sp, color = p.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 105.dp))
                        }
                    }
                    entry.person.takeIf { it.isNotBlank() }?.let {
                        Text(if (income) "from $it" else "$it's money", fontSize = 10.sp, color = p.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 105.dp))
                    }
                    if (entry.kind == KIND_EXPENSE) {
                        MoneyStats.sourceNote(entry.source, entry.paidBy)?.let { Text(it, fontSize = 10.sp, color = p.ink2, maxLines = 1) }
                    }
                    if (entry.excludeFromBudget) BcTagLabel("No budget")
                    tags.take(2).forEach { t -> BcTagLabel(t, tagColors[t.lowercase()]) }
                    if (tags.size > 2) Text("+" + (tags.size - 2), fontSize = 10.sp, color = p.ink2)
                    if (showDate) Text(dayLabel(entry.date), fontSize = 9.5.sp, color = p.ink2, maxLines = 1)
                }
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, modifier = Modifier.background(p.surface)) {
            BcMenuItem(R.drawable.lc_file_text, "Bill details") { menu = false; onClick() }
            BcMenuItem(R.drawable.lc_copy, "Copy as new transaction") { menu = false; onCopy() }
            BcMenuItem(R.drawable.lc_trash, "Delete") { menu = false; onDelete() }
        }
    }
}

/** A tag: its name on a faint highlighter fill. */
@Composable
internal fun BcTagLabel(text: String, color: Long? = null) {
    val p = LocalPaper.current
    Text(
        text, fontSize = 10.sp, lineHeight = 12.sp, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .widthIn(max = 84.dp)
            .clip(RoundedCornerShape(6.dp))
            .background((if (color != null) argbColor(color) else p.sun).copy(alpha = 0.25f))
            .padding(horizontal = 5.dp, vertical = 2.dp),
    )
}

/** The bar that replaces the floating nav while entries are being picked. */
@Composable
private fun BcBatchBar(count: Int, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPaper.current
    val enabled = count > 0
    Column(modifier = modifier.fillMaxWidth().navigationBarsPadding().padding(start = 17.dp, end = 17.dp, bottom = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).background(p.surface).padding(horizontal = 11.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            Column(
                modifier = Modifier
                    .heightIn(min = 52.dp)
                    .widthIn(min = 120.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = enabled, role = Role.Button, onClick = onDelete)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                PaperIcon(R.drawable.lc_trash, size = 19.dp, tint = if (enabled) p.bad else p.ink2.copy(alpha = 0.5f))
                Spacer(Modifier.height(6.dp))
                Text("Delete", fontSize = 11.sp, color = if (enabled) p.bad else p.ink2.copy(alpha = 0.5f), textAlign = TextAlign.Center)
            }
        }
    }
}

/** The filter dialog: what kind, which entries, whose money, and the order. Nothing changes until Confirm. */
@Composable
internal fun BcFilterDialog(
    kind: Int,
    flag: Int,
    person: String,
    sortIndex: Int,
    people: List<String>,
    onApply: (kind: Int, flag: Int, person: String, sortIndex: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var k by remember { mutableIntStateOf(kind) }
    var f by remember { mutableIntStateOf(flag) }
    var who by remember { mutableStateOf(person) }
    var s by remember { mutableIntStateOf(sortIndex) }
    PaperDialog(
        title = "Filter",
        onDismiss = onDismiss,
        confirmText = "Confirm",
        onConfirm = { onApply(k, f, who, s) },
    ) {
        MonoLabel("Type")
        ChipFlow {
            listOf(-1 to "All", KIND_EXPENSE to "Expense", KIND_INCOME to "Income", KIND_TRANSFER to "Transfer").forEach { (value, label) ->
                PaperPill(label, k == value, { k = value })
            }
        }
        MonoLabel("Show")
        ChipFlow {
            listOf(0 to "All", 1 to "To decide", 2 to "Paid by others").forEach { (value, label) ->
                PaperPill(label, f == value, { f = value })
            }
        }
        if (people.isNotEmpty()) {
            MonoLabel("Person")
            ChipFlow {
                PaperPill("All", who.isEmpty(), { who = "" })
                people.forEach { n -> PaperPill(n, MoneyStats.samePerson(n, who), { who = n }) }
            }
        }
        MonoLabel("Order")
        ChipFlow { MoneyStats.Sort.entries.forEachIndexed { i, o -> PaperPill(o.label, s == i, { s = i }) } }
        PaperButton("Clear Filter", { k = -1; f = 0; who = ""; s = 0 }, style = PaperButtonStyle.Ghost, small = true)
    }
}
