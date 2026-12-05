package com.lifetracker.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.R
import com.lifetracker.app.ui.theme.LocalPaper

/** BeeCount's Mine tab: the settings of this part of the app, in rounded cards. */
@Composable
internal fun BcMineScreen(
    rangeLabel: String,
    peopleCount: Int,
    startingBalance: String,
    currency: String,
    onBackToApp: () -> Unit,
    onRange: () -> Unit,
    onPeople: () -> Unit,
    onSaved: () -> Unit,
    tagCount: Int,
    onCategories: () -> Unit,
    onAccounts: () -> Unit,
    onTags: () -> Unit,
    budgetLabel: String,
    onBudget: () -> Unit,
    ledgerLabel: String,
    onLedgers: () -> Unit,
    onStart: () -> Unit,
    onCurrency: () -> Unit,
) {
    val p = LocalPaper.current
    val inset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        Row(modifier = Modifier.fillMaxWidth().height(64.dp).padding(start = 17.dp, end = 17.dp, top = 6.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Mine", fontSize = 23.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = 17.dp, end = 17.dp, bottom = BcNavClearance + inset + 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BcMineCard {
                BcMenuRow(R.drawable.lc_chevron_left, "Back to Kairos", "Leave Money and go to the rest of the app", onBackToApp)
            }
            BcMineCard {
                BcMenuRow(R.drawable.lc_calendar_range, "Time range", rangeLabel, onRange)
                BcMineDivider()
                BcMenuRow(R.drawable.lc_users, "People", if (peopleCount == 0) "Nobody yet" else "$peopleCount", onPeople)
                BcMineDivider()
                BcMenuRow(R.drawable.lc_repeat, "Saved items", "Repeating items and quick buttons", onSaved)
            }
            BcMineCard {
                BcMenuRow(R.drawable.lc_grid_2x2, "Category Management", "Categories and subcategories, in order", onCategories)
                BcMineDivider()
                BcMenuRow(R.drawable.lc_wallet, "Asset Management", "Accounts: cash, banks, cards, wallets", onAccounts)
                BcMineDivider()
                BcMenuRow(R.drawable.lc_tag, "Tags", if (tagCount == 0) "No tags yet" else "$tagCount", onTags)
                BcMineDivider()
                BcMenuRow(R.drawable.lc_target, "Budget", budgetLabel, onBudget)
                BcMineDivider()
                BcMenuRow(R.drawable.lc_receipt_text, "Ledgers", ledgerLabel, onLedgers)
            }
            BcMineCard {
                BcMenuRow(R.drawable.lc_wallet, "Money I started with", startingBalance, onStart)
                BcMineDivider()
                BcMenuRow(R.drawable.lc_landmark, "Currency", currency, onCurrency)
            }
        }
    }
}

@Composable
private fun BcMineCard(content: @Composable () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().clip(BcCardShape).background(LocalPaper.current.surface)) { content() }
}

@Composable
private fun BcMineDivider() {
    Box(Modifier.fillMaxWidth().padding(start = 44.dp, end = 12.dp).height(1.dp).background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.06f)))
}
