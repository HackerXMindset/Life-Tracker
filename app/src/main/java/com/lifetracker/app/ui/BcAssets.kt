package com.lifetracker.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import com.lifetracker.app.R
import com.lifetracker.app.ui.theme.PaperDialog
import com.lifetracker.app.ui.theme.PaperField
import com.lifetracker.app.ui.theme.PaperPill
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.data.MoneyAccountEntity
import com.lifetracker.app.data.MoneyAccountTypes
import com.lifetracker.app.data.MoneyEntryEntity
import com.lifetracker.app.data.MoneyStats
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle

/** BeeCount's Assets tab: what you hold in total, and each account with its balance. */
@Composable
internal fun BcAssetsScreen(
    accounts: List<MoneyAccountEntity>,
    entries: List<MoneyEntryEntity>,
    currency: String,
    onCreate: (MoneyAccountEntity) -> Unit,
    onDelete: (MoneyAccountEntity) -> Unit,
    usesOf: suspend (MoneyAccountEntity) -> Int,
) {
    val p = LocalPaper.current
    var making by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<MoneyAccountEntity?>(null) }
    var hiding by remember { mutableStateOf<MoneyAccountEntity?>(null) }
    var deleting by remember { mutableStateOf<MoneyAccountEntity?>(null) }
    var uses by remember { mutableStateOf<Int?>(null) }
    var collapsed by rememberSaveable { mutableStateOf(setOf("hidden")) }
    val editingId = editing?.id
    LaunchedEffect(editingId) { uses = null; uses = editing?.let { usesOf(it) } }
    val shown = accounts.filter { !it.archived }
    val hidden = accounts.filter { it.archived }
    val balances = shown.map { it to MoneyStats.accountBalance(it, entries) }
    val assets = balances.filter { it.second > 0 }.sumOf { it.second }
    val debts = balances.filter { it.second < 0 }.sumOf { -it.second }
    val net = assets - debts
    val inset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        Row(modifier = Modifier.fillMaxWidth().height(64.dp).padding(start = 17.dp, end = 17.dp, top = 6.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Assets", fontSize = 23.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
        }
        Column(
            modifier = Modifier
                .padding(horizontal = 17.dp)
                .fillMaxWidth()
                .clip(BcCardShape)
                .background(p.surface)
                .padding(horizontal = 18.dp, vertical = 17.dp),
        ) {
            Text("Net assets", fontSize = 12.sp, color = p.ink2)
            Spacer(Modifier.height(6.dp))
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontSize = 21.6.sp, fontWeight = FontWeight.Normal)) { append((if (net < 0) "-" else "") + currency + " ") }
                    append(MoneyStats.twoDecimals(net, currency))
                },
                fontSize = 36.sp, fontWeight = FontWeight.SemiBold, lineHeight = 47.sp, maxLines = 1, softWrap = false,
                color = if (net < 0) p.bad else p.ink,
            )
            Spacer(Modifier.height(17.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Assets", fontSize = 11.sp, color = p.ink2)
                    Text(MoneyStats.twoDecimals(assets, currency), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                }
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Liabilities", fontSize = 11.sp, color = p.ink2)
                    Text(MoneyStats.twoDecimals(debts, currency), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                }
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp),
            contentPadding = PaddingValues(start = 17.dp, end = 17.dp, bottom = BcNavClearance + inset + 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (balances.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().clip(BcCardShape).background(p.surface).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        PaperIcon(com.lifetracker.app.R.drawable.lc_wallet, size = 36.dp, tint = p.ink2)
                        Spacer(Modifier.height(12.dp))
                        Text("No accounts yet", fontSize = 16.sp, color = p.ink)
                        Spacer(Modifier.height(6.dp))
                        Text("Make one for cash, a bank, a card or a wallet.", fontSize = 12.sp, color = p.ink2)
                    }
                }
            } else {
                MoneyAccountTypes.all.forEach { type ->
                    val group = balances.filter { it.first.type == type }
                    if (group.isNotEmpty()) {
                        item(key = "g$type") {
                            BcAccountGroup(
                                title = MoneyAccountTypes.label(type), count = group.size, open = type !in collapsed,
                                onToggle = { collapsed = if (type in collapsed) collapsed - type else collapsed + type },
                            ) {
                                group.forEach { (account, balance) -> BcAccountRow(account, balance, currency) { editing = account } }
                            }
                        }
                    }
                }
            }
            if (hidden.isNotEmpty()) {
                item(key = "ghidden") {
                    BcAccountGroup(
                        title = "Hidden accounts", count = hidden.size, open = "hidden" !in collapsed,
                        onToggle = { collapsed = if ("hidden" in collapsed) collapsed - "hidden" else collapsed + "hidden" },
                    ) {
                        hidden.forEach { account -> BcAccountRow(account, MoneyStats.accountBalance(account, entries), currency, dim = true) { editing = account } }
                    }
                }
            }
            item { PaperButton("+ New account", { making = true }, style = PaperButtonStyle.Ghost, small = true) }
            item {
                Text("Entries with no account are not counted here. Tap an account to change, hide or delete it.", fontSize = 11.sp, color = p.ink2)
            }
        }
    }
    if (making) BcNewAccountDialog(count = accounts.size, onCreate = { onCreate(it); making = false }, onDismiss = { making = false })

    editing?.let { account ->
        BcEditAccountDialog(
            account = account,
            uses = uses,
            onSave = { onCreate(it); editing = null },
            onHide = { if (account.archived) { onCreate(account.copy(archived = false)); editing = null } else hiding = account },
            onDelete = { deleting = account },
            onDismiss = { editing = null },
        )
    }
    hiding?.let { account ->
        PaperDialog(
            title = "Hide this account?",
            onDismiss = { hiding = null },
            confirmText = "Hide",
            dismissText = "Keep",
            onConfirm = { onCreate(account.copy(archived = true)); hiding = null; editing = null },
        ) {
            Text("It won't be selectable for new records. Its history and balance are kept, and you can restore it any time.", fontSize = 13.sp, color = p.ink)
        }
    }
    deleting?.let { account ->
        PaperDialog(
            title = "Delete \"${account.name}\"?",
            onDismiss = { deleting = null },
            confirmText = "Delete",
            confirmStyle = PaperButtonStyle.Danger,
            dismissText = "Keep",
            onConfirm = { onDelete(account); deleting = null; editing = null },
        ) {
            val n = uses ?: 0
            Text(
                if (n == 0) "No records use this account." else "$n records use this account. They are kept, but will no longer name an account.",
                fontSize = 13.sp, color = p.ink,
            )
        }
    }
}

/** One collapsible card: a header with the type and how many accounts it holds, then the accounts. */
@Composable
private fun BcAccountGroup(title: String, count: Int, open: Boolean, onToggle: () -> Unit, content: @Composable () -> Unit) {
    val p = LocalPaper.current
    Column(modifier = Modifier.fillMaxWidth().clip(BcCardShape).background(p.surface)) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onToggle).padding(horizontal = 15.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("$title  $count", fontSize = 11.sp, color = p.ink2, modifier = Modifier.weight(1f))
            PaperIcon(if (open) R.drawable.lc_chevron_up else R.drawable.lc_chevron_down, size = 14.dp, tint = p.ink2)
        }
        if (open) Column(Modifier.padding(horizontal = 15.dp)) { content() }
    }
}

@Composable
private fun BcAccountRow(account: MoneyAccountEntity, balance: Double, currency: String, dim: Boolean = false, onClick: () -> Unit) {
    val p = LocalPaper.current
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Button, onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(35.dp).clip(RoundedCornerShape(12.dp)).background(p.surface2), contentAlignment = Alignment.Center) {
            IconGlyph(MoneyAccountTypes.icon(account.type), if (dim) p.ink2 else p.ink, 19.dp, fallback = account.name)
        }
        Text(account.name, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = if (dim) p.ink2 else p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(
            (if (balance < 0) "−" else "") + MoneyStats.twoDecimals(balance, currency),
            fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (balance < 0) p.bad else if (dim) p.ink2 else p.ink,
        )
    }
}

/** Change an account's name, kind and starting money; hide or restore it; delete it. */
@Composable
private fun BcEditAccountDialog(
    account: MoneyAccountEntity,
    uses: Int?,
    onSave: (MoneyAccountEntity) -> Unit,
    onHide: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(account.name) }
    var type by remember { mutableStateOf(account.type) }
    var start by remember { mutableStateOf(if (account.startBalance == 0.0) "" else java.math.BigDecimal.valueOf(account.startBalance).stripTrailingZeros().toPlainString()) }
    PaperDialog(
        title = "Edit account",
        onDismiss = onDismiss,
        confirmText = "Save",
        confirmEnabled = name.isNotBlank(),
        onConfirm = {
            onSave(account.copy(name = name.trim(), type = type, startBalance = start.replace(",", "").trim().toDoubleOrNull()?.takeIf { kotlin.math.abs(it) < 1e12 } ?: 0.0))
        },
    ) {
        PaperField(name, { name = it }, "Account Name", singleLine = true)
        ChipFlow { MoneyAccountTypes.all.forEach { t -> PaperPill(MoneyAccountTypes.label(t), type == t, { type = t }) } }
        PaperField(
            start, { start = it }, "Initial Balance", singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperButton(if (account.archived) "Restore account" else "Hide", onHide, style = PaperButtonStyle.Ghost, small = true)
            PaperButton("Delete", onDelete, style = PaperButtonStyle.Danger, small = true, enabled = uses != null)
        }
    }
}
