package com.lifetracker.app.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.data.KIND_EXPENSE
import com.lifetracker.app.data.MoneyCalendar
import com.lifetracker.app.data.MoneyEntryEntity
import com.lifetracker.app.data.MoneyStats
import com.lifetracker.app.data.MoneyViews
import com.lifetracker.app.data.Period
import com.lifetracker.app.money.MoneyBook
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperPill
import com.lifetracker.app.ui.theme.Wobble
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
private val DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)

/** Totals, how they moved, where the money went and the shops it went to, for a week, month, year or everything. */
@Composable
internal fun MoneyStatsPage(book: MoneyBook, today: LocalDate, currency: String) {
    val p = LocalPaper.current
    var period by remember { mutableStateOf<Period?>(Period.Month) }
    var anchor by remember { mutableStateOf(today) }
    val money = { value: Double -> MoneyStats.format(value, currency) }

    fun between(of: Period, day: LocalDate): List<MoneyEntryEntity> {
        val from = MoneyViews.start(of, day).toString()
        val to = MoneyViews.endExclusive(of, day).toString()
        return book.entries.filter { it.date >= from && it.date < to }
    }

    val chosen = period
    val entries = if (chosen == null) book.entries else between(chosen, anchor)
    val totals = MoneyStats.totals(entries)

    PaperCard(Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(Period.Week, Period.Month, Period.Year, null).forEach { one ->
                PaperPill(one?.label ?: "All", period == one, { period = one; anchor = today }, Modifier.testTag("stats-${one?.label ?: "All"}"))
            }
        }
        if (chosen != null) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaperButton("‹", { anchor = MoneyViews.shift(chosen, anchor, -1) }, Modifier.testTag("stats-back"), style = PaperButtonStyle.Ghost, small = true)
                Text(MoneyViews.title(chosen, anchor, today), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink, modifier = Modifier.testTag("stats-title"))
                if (MoneyViews.start(chosen, anchor).isBefore(MoneyViews.start(chosen, today))) {
                    PaperButton("›", { anchor = MoneyViews.shift(chosen, anchor, 1) }, style = PaperButtonStyle.Ghost, small = true)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("Spent ${money(totals.spent)}", fontWeight = FontWeight.Bold, fontSize = 22.sp, color = p.ink, modifier = Modifier.testTag("stats-spent"))
        Text("In ${money(totals.income)}  ·  Left ${money(totals.net)}  ·  ${entries.size} entries", fontSize = 13.sp, color = p.ink)
        if (chosen != null) {
            val before = MoneyStats.totals(between(chosen, MoneyViews.shift(chosen, anchor, -1))).spent
            MoneyViews.change(totals.spent, before)?.let { change ->
                val words = MoneyViews.changeText(change)
                val previous = MoneyViews.previousWord(chosen)
                Text(if (words == "no change") "About the same as $previous" else "$words against $previous", fontSize = 12.sp, color = p.ink2)
            }
            val days = MoneyViews.elapsedDays(chosen, anchor, today)
            Text("${money(MoneyViews.dailyAverage(totals.spent, days))} a day", fontSize = 12.sp, color = p.ink2)
        }
        if (totals.paidByOthers > 0 || totals.toDecide > 0) {
            Text("Paid by others ${money(totals.paidByOthers)}  ·  To decide ${money(totals.toDecide)}", fontSize = 12.sp, color = p.ink2)
        }
    }
    val buckets = if (chosen == null) emptyList() else MoneyViews.buckets(chosen, anchor, entries)
    val highest = buckets.maxOfOrNull { it.spent } ?: 0.0
    if (highest > 0) {
        PaperCard(Modifier.fillMaxWidth()) {
            Text("Spending over time", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
            MoneyViews.busiest(buckets)?.let {
                val at = if (chosen == Period.Year) it.start.format(MONTH) else it.start.format(DAY)
                Text("Most on $at: ${money(it.spent)}", fontSize = 12.sp, color = p.ink2)
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
                buckets.forEach { bucket ->
                    val tall = (bucket.spent / highest * 100).toFloat().coerceIn(0f, 100f)
                    Box(Modifier.weight(1f).height((tall + if (bucket.spent > 0) 2f else 0f).dp).background(p.ink, Wobble.Small))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                buckets.forEachIndexed { i, bucket ->
                    // A month of days has no room for every number.
                    val label = if (buckets.size <= 12 || i % 5 == 0) bucket.label else ""
                    Text(label, fontSize = 10.sp, color = p.ink2, textAlign = TextAlign.Center, maxLines = 1, softWrap = false, modifier = Modifier.weight(1f))
                }
            }
        }
    }
    ByCategory(book, entries, money)
    val places = MoneyViews.places(entries.filter(MoneyStats::countsAgainstAllowance), KIND_EXPENSE).take(8)
    if (places.isNotEmpty()) {
        PaperCard(Modifier.fillMaxWidth()) {
            Text("Top places", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
            places.forEach { place ->
                Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    Text("${place.name}  ×${place.count}", fontSize = 13.sp, color = p.ink, modifier = Modifier.weight(1f))
                    Text(money(place.total), fontSize = 13.sp, color = p.ink)
                }
            }
        }
    }
}

/** A month at a glance: what went out and came in on each day, and the chosen day's entries. */
@Composable
internal fun MoneyCalendarPage(
    book: MoneyBook,
    today: LocalDate,
    currency: String,
    list: @Composable (String, List<MoneyEntryEntity>) -> Unit,
) {
    val p = LocalPaper.current
    var month by remember { mutableStateOf(YearMonth.from(today)) }
    var picked by remember { mutableStateOf(today) }
    val perDay = MoneyCalendar.perDay(book.entries)

    PaperCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperButton("‹", { month = month.minusMonths(1); picked = month.atDay(1) }, Modifier.testTag("calendar-back"), style = PaperButtonStyle.Ghost, small = true)
            Text(month.atDay(1).format(MONTH), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink, modifier = Modifier.testTag("calendar-month"))
            PaperButton("›", { month = month.plusMonths(1); picked = month.atDay(1) }, style = PaperButtonStyle.Ghost, small = true)
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEach {
                Text(it, fontSize = 11.sp, color = p.ink2, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            }
        }
        MoneyCalendar.grid(month).chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    val numbers = perDay[day.toString()]
                    val mine = YearMonth.from(day) == month
                    Column(
                        Modifier.weight(1f).padding(1.dp).height(56.dp).clip(Wobble.Small)
                            .border(if (day == picked) 2.dp else 1.dp, if (day == picked) p.ink else p.line, Wobble.Small)
                            .clickable { picked = day; month = YearMonth.from(day) }
                            .testTag("calendar-$day"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(day.dayOfMonth.toString(), fontSize = 12.sp, color = if (mine) p.ink else p.ink2, fontWeight = if (day == today) FontWeight.Bold else FontWeight.Normal)
                        val spent = numbers?.first ?: 0.0
                        val income = numbers?.second ?: 0.0
                        if (spent > 0) Text("−" + MoneyCalendar.short(spent), fontSize = 10.sp, color = p.ink, maxLines = 1)
                        if (income > 0) Text("+" + MoneyCalendar.short(income), fontSize = 10.sp, color = p.accent, maxLines = 1)
                    }
                }
            }
        }
    }
    list("${picked.format(DAY)} (${MoneyStats.format(perDay[picked.toString()]?.first ?: 0.0, currency)} spent)", book.entries.filter { it.date == picked.toString() })
}
