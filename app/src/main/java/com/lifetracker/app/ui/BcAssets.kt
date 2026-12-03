package com.lifetracker.app.ui

import androidx.compose.foundation.background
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
) {
    val p = LocalPaper.current
    var making by remember { mutableStateOf(false) }
    val shown = accounts.filter { !it.archived }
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
                item {
                    Column(modifier = Modifier.fillMaxWidth().clip(BcCardShape).background(p.surface).padding(horizontal = 15.dp, vertical = 4.dp)) {
                        balances.forEachIndexed { i, (account, balance) ->
                            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.06f)))
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(Modifier.size(34.dp).clip(RoundedCornerShape(12.dp)).background(p.surface2), contentAlignment = Alignment.Center) {
                                    IconGlyph(MoneyAccountTypes.icon(account.type), p.ink, 19.dp, fallback = account.name)
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(account.name, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = p.ink, maxLines = 1)
                                    Text(MoneyAccountTypes.label(account.type), fontSize = 11.sp, color = p.ink2)
                                }
                                Text(
                                    (if (balance < 0) "−" else "") + MoneyStats.twoDecimals(balance, currency),
                                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (balance < 0) p.bad else p.ink,
                                )
                            }
                        }
                    }
                }
            }
            item { PaperButton("+ New account", { making = true }, style = PaperButtonStyle.Ghost, small = true) }
            item {
                Text("Entries with no account are not counted here.", fontSize = 11.sp, color = p.ink2)
            }
        }
    }
    if (making) BcNewAccountDialog(count = accounts.size, onCreate = { onCreate(it); making = false }, onDismiss = { making = false })
}
