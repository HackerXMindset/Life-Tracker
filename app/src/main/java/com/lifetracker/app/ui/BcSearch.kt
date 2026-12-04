package com.lifetracker.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.R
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

/**
 * BeeCount's Search page: a search box, recent searches while it is empty, and the matches with their totals underneath.
 * Looks at every entry, whatever the time range is.
 */
@Composable
internal fun BcSearchScreen(
    entries: List<MoneyEntryEntity>,
    categories: List<MoneyCategoryEntity>,
    accounts: List<MoneyAccountEntity>,
    currency: String,
    recent: List<String>,
    onBack: () -> Unit,
    onRemember: (String) -> Unit,
    onClearRecent: () -> Unit,
    onEntry: (MoneyEntryEntity) -> Unit,
    onCopy: (MoneyEntryEntity) -> Unit,
    onDelete: (MoneyEntryEntity) -> Unit,
    onDeleteMany: (List<MoneyEntryEntity>) -> Unit,
) {
    val p = LocalPaper.current
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    var query by rememberSaveable { mutableStateOf("") }
    var batch by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var askDelete by remember { mutableStateOf(false) }
    val inset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val searching = query.isNotBlank()
    val results = remember(entries, categories, query) {
        if (query.isBlank()) emptyList()
        else entries.filter { e ->
            val title = if (e.kind == KIND_TRANSFER) "Transfer" else categories.named(e.categoryId).name
            MoneyStats.matches(e, title, query)
        }
    }
    val spent = results.filter { it.kind == KIND_EXPENSE }.sumOf { it.amount }
    val income = results.filter { it.kind == KIND_INCOME }.sumOf { it.amount }
    fun money(v: Double) = MoneyStats.twoDecimals(v, currency)
    fun submit() { onRemember(query); focusManager.clearFocus() }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().height(56.dp).padding(start = 6.dp, end = 17.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BcIconButton(R.drawable.lc_chevron_left, { if (batch) { batch = false; selected = emptySet() } else onBack() })
            Row(
                modifier = Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(13.dp)).background(p.surface2).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PaperIcon(R.drawable.lc_search, size = 18.dp, tint = p.ink2)
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text("Search notes, categories, amounts or tags", fontSize = 13.sp, color = p.ink2, maxLines = 1)
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 13.sp, color = p.ink),
                        cursorBrush = SolidColor(p.ink),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submit() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }
                if (query.isNotEmpty()) {
                    Box(Modifier.size(28.dp).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button) { query = ""; batch = false; selected = emptySet() }, contentAlignment = Alignment.Center) {
                        PaperIcon(R.drawable.lc_x, size = 16.dp, tint = p.ink2)
                    }
                }
            }
        }

        if (!searching) {
            Column(modifier = Modifier.fillMaxSize().padding(horizontal = 17.dp, vertical = 12.dp)) {
                if (recent.isNotEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Recent searches", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.ink, modifier = Modifier.weight(1f))
                        Text(
                            "Clear search history", fontSize = 11.sp, color = p.ink2,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onClearRecent).padding(horizontal = 6.dp, vertical = 6.dp),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    ChipFlow(maxLines = 6) { recent.forEach { r -> com.lifetracker.app.ui.theme.PaperPill(r, false, { query = r; onRemember(r) }) } }
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        PaperIcon(R.drawable.lc_search, size = 36.dp, tint = p.ink2)
                        Spacer(Modifier.height(12.dp))
                        Text("Enter keywords to start searching", fontSize = 14.sp, color = p.ink2, textAlign = TextAlign.Center)
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier.padding(horizontal = 17.dp).fillMaxWidth().clip(BcCardShape).background(p.surface).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (results.size == 1) "1 result" else "${results.size} results", fontSize = 12.sp, color = p.ink2, modifier = Modifier.weight(1f))
                    if (results.isNotEmpty()) {
                        Text(
                            if (batch) "Done" else "Batch Operations", fontSize = 11.sp, color = p.ink2,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { batch = !batch; selected = emptySet() }.padding(horizontal = 6.dp, vertical = 6.dp),
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Expense total", fontSize = 11.sp, color = p.ink2)
                        Text(money(spent), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Income total", fontSize = 11.sp, color = p.ink2)
                        Text(money(income), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.accent)
                    }
                }
                if (batch) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${selected.size} selected", fontSize = 12.sp, color = p.ink, modifier = Modifier.weight(1f))
                        PaperButton(if (selected.size == results.size) "Deselect all" else "Select all", { selected = if (selected.size == results.size) emptySet() else results.map { it.id }.toSet() }, style = PaperButtonStyle.Ghost, small = true)
                        PaperButton("Delete", { askDelete = true }, style = PaperButtonStyle.Danger, small = true, enabled = selected.isNotEmpty())
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (results.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    PaperIcon(R.drawable.lc_receipt_text, size = 36.dp, tint = p.ink2)
                    Spacer(Modifier.height(12.dp))
                    Text("No matching results found", fontSize = 14.sp, color = p.ink2)
                }
            } else {
                val days = results.groupBy { it.date }.toList()
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 17.dp).clip(RoundedCornerShape(22.dp)).background(p.surface).padding(horizontal = 15.dp),
                    contentPadding = PaddingValues(bottom = inset + 16.dp),
                ) {
                    days.forEachIndexed { index, (date, list) ->
                        item(key = "d$date") { BcDayHeader(date, list, currency, hidden = false, first = index == 0) }
                        itemsIndexed(list, key = { _, e -> "e" + e.id }) { i, entry ->
                            Column {
                                if (i > 0) BcRowDivider()
                                BcEntryRow(
                                    entry = entry,
                                    category = categories.named(entry.categoryId),
                                    accounts = accounts,
                                    amountText = money(entry.amount),
                                    showDate = false,
                                    batch = batch,
                                    selected = entry.id in selected,
                                    onClick = {
                                        if (batch) selected = if (entry.id in selected) selected - entry.id else selected + entry.id
                                        else { onRemember(query); onEntry(entry) }
                                    },
                                    onCopy = { onCopy(entry) },
                                    onDelete = { onDelete(entry) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (askDelete) {
        PaperDialog(
            title = "Confirm Delete",
            onDismiss = { askDelete = false },
            confirmText = "Delete",
            confirmStyle = PaperButtonStyle.Danger,
            onConfirm = {
                onDeleteMany(results.filter { it.id in selected })
                selected = emptySet(); askDelete = false; batch = false
            },
        ) {
            Text("Are you sure you want to delete the selected ${selected.size} transactions? This action cannot be undone.", fontSize = 13.sp, color = p.ink2)
        }
    }
}
