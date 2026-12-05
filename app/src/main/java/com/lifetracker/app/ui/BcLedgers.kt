package com.lifetracker.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.R
import com.lifetracker.app.data.MoneyEntryEntity
import com.lifetracker.app.data.MoneyLedgerEntity
import com.lifetracker.app.data.MoneyStats
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperDialog
import com.lifetracker.app.ui.theme.PaperField

/** One money book as the Ledgers page shows it (the main book has an empty [id]). */
internal class BcLedgerRow(val id: String, val name: String, val currency: String, val start: Double)

/** What the editor is doing: [id] null for a new book, "" for the main one. */
private class LedgerEdit(val id: String?, val name: String, val currency: String, val start: Double)

/**
 * BeeCount's Ledgers page: each money book with its record count and balance. Tap one to open it; the pencil changes its
 * name, currency and starting money (or deletes it). Every book keeps its own entries and budget.
 */
@Composable
internal fun BcLedgersScreen(
    rows: List<BcLedgerRow>,
    currentId: String,
    entries: List<MoneyEntryEntity>,
    defaultCurrency: String,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onAdd: (name: String, currency: String, start: Double) -> Unit,
    onEdit: (id: String, name: String, currency: String, start: Double) -> Unit,
    onDelete: (String) -> Unit,
) {
    val p = LocalPaper.current
    var edit by remember { mutableStateOf<LedgerEdit?>(null) }
    var deleting by remember { mutableStateOf<BcLedgerRow?>(null) }
    val inset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val byLedger = remember(entries) { entries.groupBy { it.ledgerId } }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        BcPageHeader("Ledgers", onBack) {
            BcIconButton(R.drawable.lc_plus, { edit = LedgerEdit(null, "", defaultCurrency, 0.0) })
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 17.dp, end = 17.dp, top = 4.dp, bottom = inset + 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            rows.forEach { row ->
                item(key = "l" + row.id) {
                    val list = byLedger[row.id].orEmpty()
                    val balance = MoneyStats.balance(row.start, MoneyStats.totals(list))
                    val on = row.id == currentId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(BcCardShape)
                            .background(p.surface)
                            .then(if (on) Modifier.border(1.5.dp, p.sun, BcCardShape) else Modifier)
                            .clickable(role = Role.Button) { onOpen(row.id) }
                            .padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(if (on) p.sun.copy(alpha = 0.45f) else p.surface2), contentAlignment = Alignment.Center) {
                            PaperIcon(if (on) R.drawable.lc_check else R.drawable.lc_receipt_text, size = 20.dp, tint = p.ink)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(row.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                (if (list.size == 1) "1 record" else "${list.size} records") + " · " + row.currency,
                                fontSize = 11.sp, color = p.ink2, maxLines = 1,
                            )
                        }
                        Text(
                            (if (balance < 0) "-" else "") + row.currency + " " + MoneyStats.twoDecimals(balance, row.currency),
                            fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (balance < 0) p.bad else p.ink, maxLines = 1,
                        )
                        Box(Modifier.size(40.dp).clip(CircleShape).clickable(role = Role.Button) { edit = LedgerEdit(row.id, row.name, row.currency, row.start) }, contentAlignment = Alignment.Center) {
                            PaperIcon(R.drawable.lc_pencil_line, size = 18.dp, tint = p.ink2)
                        }
                    }
                }
            }
            item {
                PaperButton("+ New ledger", { edit = LedgerEdit(null, "", defaultCurrency, 0.0) }, style = PaperButtonStyle.Ghost, modifier = Modifier.fillMaxWidth())
            }
            item {
                Text(
                    "Each ledger keeps its own records, budget, currency and starting money. Categories, accounts and tags are shared. Accounts add up money from every ledger.",
                    fontSize = 11.sp, color = p.ink2, modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }

    edit?.let { e ->
        val isMain = e.id == ""
        var name by remember(e) { mutableStateOf(e.name) }
        var currency by remember(e) { mutableStateOf(e.currency) }
        var start by remember(e) { mutableStateOf(if (e.start == 0.0) "" else java.math.BigDecimal.valueOf(e.start).stripTrailingZeros().toPlainString()) }
        PaperDialog(
            title = if (e.id == null) "New ledger" else "Edit ledger",
            onDismiss = { edit = null },
            confirmText = "Save",
            confirmEnabled = name.isNotBlank() && currency.isNotBlank(),
            onConfirm = {
                val amount = start.replace(",", "").trim().toDoubleOrNull()?.takeIf { kotlin.math.abs(it) < 1e12 } ?: 0.0
                if (e.id == null) onAdd(name.trim(), currency.trim(), amount) else onEdit(e.id, name.trim(), currency.trim(), amount)
                edit = null
            },
        ) {
            PaperField(name, { if (it.length <= 24) name = it }, "Ledger name", singleLine = true)
            PaperField(currency, { if (it.length <= 4) currency = it }, "Currency symbol", singleLine = true)
            PaperField(
                start, { start = it }, "Money in it before you began", singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            if (!isMain && e.id != null) {
                PaperButton("Delete this ledger", { deleting = rows.firstOrNull { it.id == e.id }; edit = null }, style = PaperButtonStyle.Danger, small = true)
            }
        }
    }

    deleting?.let { row ->
        val count = byLedger[row.id].orEmpty().size
        PaperDialog(
            title = "Delete \"${row.name}\"?",
            onDismiss = { deleting = null },
            confirmText = "Delete",
            confirmStyle = PaperButtonStyle.Danger,
            dismissText = "Keep",
            onConfirm = { onDelete(row.id); deleting = null },
        ) {
            Text(
                (if (count == 0) "This ledger has no records." else "Its $count records and its budgets are deleted with it.") + " This can't be undone.",
                fontSize = 13.sp, color = p.ink,
            )
        }
    }
}
