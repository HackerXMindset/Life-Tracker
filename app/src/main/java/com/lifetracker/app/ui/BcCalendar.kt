package com.lifetracker.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.R
import com.lifetracker.app.data.MoneyAccountEntity
import com.lifetracker.app.data.MoneyCalendar
import com.lifetracker.app.data.MoneyCategoryEntity
import com.lifetracker.app.data.MoneyEntryEntity
import com.lifetracker.app.data.MoneyStats
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DayStyle
import java.util.Locale

private val MONTH_TITLE = DateTimeFormatter.ofPattern("MMMM yyyy")
private val DAY_TITLE = DateTimeFormatter.ofPattern("MMMM d")

/** BeeCount's Calendar page: a month with what was spent and earned under each day, and the chosen day's entries below. */
@Composable
internal fun BcCalendarScreen(
    entries: List<MoneyEntryEntity>,
    categories: List<MoneyCategoryEntity>,
    accounts: List<MoneyAccountEntity>,
    currency: String,
    onBack: () -> Unit,
    onAdd: (LocalDate) -> Unit,
    onEntry: (MoneyEntryEntity) -> Unit,
    onCopy: (MoneyEntryEntity) -> Unit,
    onDelete: (MoneyEntryEntity) -> Unit,
) {
    val p = LocalPaper.current
    val today = LocalDate.now()
    var monthText by rememberSaveable { mutableStateOf(YearMonth.from(today).toString()) }
    var selectedText by rememberSaveable { mutableStateOf(today.toString()) }
    val month = runCatching { YearMonth.parse(monthText) }.getOrDefault(YearMonth.from(today))
    val selected = runCatching { LocalDate.parse(selectedText) }.getOrDefault(today)
    val inset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val perDay = remember(entries) { MoneyCalendar.perDay(entries) }
    val days = remember(month) { MoneyCalendar.grid(month) }
    val ofDay = remember(entries, selected) { entries.filter { it.date == selected.toString() } }

    fun pick(d: LocalDate) { selectedText = d.toString(); monthText = YearMonth.from(d).toString() }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        BcPageHeader("Calendar", onBack) {
            Text(
                "Today", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = p.ink,
                modifier = Modifier.clip(RoundedCornerShape(11.dp)).background(p.surface2).clickable(role = Role.Button) { pick(today) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
            Spacer(Modifier.size(11.dp))
        }
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 17.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(p.surface).padding(horizontal = 8.dp, vertical = 10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    BcIconButton(R.drawable.lc_chevron_left, { monthText = month.minusMonths(1).toString() })
                    Text(month.format(MONTH_TITLE), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = p.ink, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                    BcIconButton(R.drawable.lc_chevron_right, { monthText = month.plusMonths(1).toString() })
                }
                Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp)) {
                    for (i in 1..7) {
                        Text(
                            java.time.DayOfWeek.of(i).getDisplayName(DayStyle.SHORT, Locale.getDefault()),
                            fontSize = 11.sp, color = p.ink2, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                        )
                    }
                }
                days.chunked(7).forEach { week ->
                    Row(modifier = Modifier.fillMaxWidth().height(64.dp)) {
                        week.forEach { day ->
                            val inMonth = YearMonth.from(day) == month
                            val isSelected = day == selected
                            val isToday = day == today
                            val amounts = perDay[day.toString()]
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(64.dp)
                                    .alpha(if (inMonth) 1f else 0.35f)
                                    .clickable { pick(day) },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Spacer(Modifier.height(2.dp))
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(
                                            when {
                                                isSelected -> p.sun.copy(alpha = 0.6f)
                                                isToday -> p.ink.copy(alpha = 0.09f)
                                                else -> androidx.compose.ui.graphics.Color.Transparent
                                            },
                                        )
                                        .then(if (isToday && !isSelected) Modifier.border(1.dp, p.ink.copy(alpha = 0.5f), RoundedCornerShape(12.dp)) else Modifier),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(day.dayOfMonth.toString(), fontSize = 13.sp, fontWeight = if (isSelected || isToday) FontWeight.SemiBold else FontWeight.Normal, color = p.ink)
                                }
                                if (amounts != null) {
                                    if (amounts.first > 0) Text("-" + MoneyCalendar.short(amounts.first), fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = p.ink, maxLines = 1, lineHeight = 11.sp)
                                    if (amounts.second > 0) Text("+" + MoneyCalendar.short(amounts.second), fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = p.accent, maxLines = 1, lineHeight = 11.sp)
                                }
                            }
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(selected.format(DAY_TITLE), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                Text(selected.dayOfWeek.getDisplayName(DayStyle.SHORT, Locale.getDefault()), fontSize = 12.sp, color = p.ink2, modifier = Modifier.weight(1f))
                PaperButton("Add entry on this day", { onAdd(selected) }, small = true)
            }
            Column(modifier = Modifier.fillMaxWidth().clip(BcCardShape).background(p.surface).padding(horizontal = 15.dp)) {
                if (ofDay.isEmpty()) {
                    Text("No transactions", fontSize = 13.sp, color = p.ink2, modifier = Modifier.padding(vertical = 22.dp).fillMaxWidth(), textAlign = TextAlign.Center)
                } else {
                    ofDay.forEachIndexed { i, entry ->
                        if (i > 0) BcRowDivider()
                        BcEntryRow(
                            entry = entry,
                            category = categories.named(entry.categoryId),
                            accounts = accounts,
                            amountText = MoneyStats.twoDecimals(entry.amount, currency),
                            showDate = false,
                            batch = false,
                            selected = false,
                            onClick = { onEntry(entry) },
                            onCopy = { onCopy(entry) },
                            onDelete = { onDelete(entry) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(inset + 16.dp))
        }
    }
}
