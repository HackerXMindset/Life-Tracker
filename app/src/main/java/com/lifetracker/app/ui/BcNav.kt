package com.lifetracker.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.R
import com.lifetracker.app.ui.theme.LocalPaper

/** The tabs inside the Money screen, in BeeCount's order. [Record] is a button that opens the Add screen, never a page. */
internal object BcTab {
    const val Home = 0
    const val Stats = 1
    const val Record = 2
    const val Assets = 3
    const val Mine = 4
}

private class BcNavItem(val tab: Int, val label: String, @DrawableRes val icon: Int)

private val NAV_ITEMS = listOf(
    BcNavItem(BcTab.Home, "Home", R.drawable.lc_receipt),
    BcNavItem(BcTab.Stats, "Stats", R.drawable.lc_chart_pie),
    BcNavItem(BcTab.Record, "Record", R.drawable.lc_circle_plus),
    BcNavItem(BcTab.Assets, "Assets", R.drawable.lc_wallet),
    BcNavItem(BcTab.Mine, "Mine", R.drawable.lc_user_round),
)

/** Height the pill and its gap take above the system bar, so lists can leave room under them. */
internal val BcNavClearance = 68.dp

/**
 * BeeCount's floating pill bar: 56 high, 16 from the sides, 12 above the system bar, five equal cells. The chosen tab gets
 * a soft highlighter pill behind it. Record is not a tab: it opens the Add screen.
 */
@Composable
internal fun BcPillNav(selected: Int, onSelect: (Int) -> Unit, onRecord: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPaper.current
    val shape = RoundedCornerShape(28.dp)
    Box(modifier = modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .shadow(6.dp, shape, clip = false, ambientColor = Color.Black.copy(alpha = 0.08f), spotColor = Color.Black.copy(alpha = 0.12f))
                .clip(shape)
                .background(p.surface),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            NAV_ITEMS.forEach { item ->
                val on = item.tab == selected && item.tab != BcTab.Record
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                        .clickable(role = Role.Tab) { if (item.tab == BcTab.Record) onRecord() else onSelect(item.tab) },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(22.dp))
                            .background(if (on) p.sun.copy(alpha = 0.35f) else Color.Transparent)
                            .padding(horizontal = if (on) 14.dp else 2.dp, vertical = if (on) 6.dp else 0.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(1.dp),
                    ) {
                        PaperIcon(item.icon, size = 22.dp, tint = if (on) p.ink else p.ink2)
                        Text(
                            item.label, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (on) p.ink else p.ink2,
                        )
                    }
                }
            }
        }
    }
}
