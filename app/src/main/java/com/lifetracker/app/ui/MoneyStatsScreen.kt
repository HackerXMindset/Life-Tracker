package com.lifetracker.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lifetracker.app.data.KIND_EXPENSE
import com.lifetracker.app.data.KIND_INCOME
import com.lifetracker.app.data.MoneyCategoryEntity
import com.lifetracker.app.data.MoneyEntryEntity
import com.lifetracker.app.data.MoneyStats
import com.lifetracker.app.data.MoneyViews
import com.lifetracker.app.data.Period
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperPill
import com.lifetracker.app.ui.theme.PaperSegmented
import java.time.LocalDate
import java.time.YearMonth

/**
 * What the Money screen is asked to show after a tap in Stats → Money: the entries of one category or one place
 * ([categoryId] or [placeKey]; null means any) in the stretch of time that was being looked at ([from] to [toExclusive]).
 */
data class MoneyJump(
    val categoryId: String?,
    val placeKey: String?,
    val from: String,
    val toExclusive: String,
    val label: String,
) {
    fun matches(entry: MoneyEntryEntity): Boolean =
        entry.date >= from && entry.date < toExclusive &&
            (categoryId == null || entry.categoryId == categoryId) &&
            (placeKey == null || MoneyViews.placeKey(entry.name) == placeKey)
}

/** A one-time hand-off from Stats → Money to the Money screen. */
object MoneyJumps {
    @Volatile private var pending: MoneyJump? = null

    fun send(jump: MoneyJump) {
        pending = jump
    }

    /** The waiting request, once; null when there is none. */
    fun take(): MoneyJump? = pending.also { pending = null }
}

/**
 * Stats → Money: spending by day, week, month or year. The Money screen itself is only your total balance and your
 * entries, so every time-frame view lives here. Tap a category or a place to see its entries on the Money screen.
 */
@Composable
fun MoneyStatsScreen(
    onBack: () -> Unit,
    onShowEntries: () -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp = 24.dp,
    vm: MoneyViewModel = viewModel(),
) {
    val paper = LocalPaper.current
    BackHandler(onBack = onBack)
    val period by vm.period.collectAsState()
    val anchor by vm.anchor.collectAsState()
    val previous by vm.previousEntries.collectAsState()
    val entries by vm.entries.collectAsState()
    val categories by vm.categories.collectAsState()
    val currency by vm.currency.collectAsState()

    val totals = MoneyStats.totals(entries)
    val previousTotals = remember(previous) { MoneyStats.totals(previous) }
    val today = remember { LocalDate.now() }
    val title = remember(period, anchor, today) { MoneyViews.title(period, anchor, today) }
    val buckets = remember(entries, period, anchor) { MoneyViews.buckets(period, anchor, entries) }
    var selectedDay by remember(period, anchor) { mutableStateOf<LocalDate?>(null) }
    var calendarMode by remember { mutableStateOf(false) }
    fun money(v: Double) = MoneyStats.format(v, currency)

    fun jump(categoryId: String?, placeKey: String?) {
        val day = selectedDay
        val jump = if (day != null) {
            MoneyJump(categoryId, placeKey, day.toString(), day.plusDays(1).toString(), dayLabel(day.toString()))
        } else {
            MoneyJump(categoryId, placeKey, MoneyViews.start(period, anchor).toString(), MoneyViews.endExclusive(period, anchor).toString(), title)
        }
        MoneyJumps.send(jump)
        onShowEntries()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { SettingsTop("Money", "Spending by day, week, month or year", onBack) }
        item { PaperSegmented(Period.entries.map { it.label }, period.ordinal, { vm.setPeriod(Period.entries[it]) }) }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PaperButton("‹", { vm.shift(-1) }, style = PaperButtonStyle.Ghost, small = true)
                PaperButton(title, vm::goToday, style = PaperButtonStyle.Ghost, small = true, modifier = Modifier.weight(1f))
                PaperButton("›", { vm.shift(1) }, style = PaperButtonStyle.Ghost, small = true)
            }
        }
        item {
            PaperCard(modifier = Modifier.fillMaxWidth()) {
                MonoLabel("Spent · $title")
                Text(money(totals.spent), fontSize = 36.sp, fontWeight = FontWeight.Bold, color = paper.ink, modifier = Modifier.padding(top = 2.dp))
                val change = MoneyViews.change(totals.spent, previousTotals.spent)
                if (change != null) {
                    val said = MoneyViews.changeText(change)
                    Text(
                        if (said == "no change") "About the same as ${MoneyViews.previousWord(period)}" else "$said vs ${MoneyViews.previousWord(period)}",
                        fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        color = when {
                            change > 0.005 -> paper.bad
                            change < -0.005 -> paper.accent
                            else -> paper.ink2
                        },
                    )
                }
                Row(modifier = Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MoneyStat("In", money(totals.income), Modifier.weight(1f))
                    MoneyStat("Saved", money(totals.net), Modifier.weight(1f))
                    if (period == Period.Day) {
                        MoneyStat("Entries", entries.size.toString(), Modifier.weight(1f))
                    } else {
                        val days = MoneyViews.elapsedDays(period, anchor, today)
                        MoneyStat("Per day", money(MoneyViews.dailyAverage(totals.spent, days)), Modifier.weight(1f))
                    }
                }
                if (totals.paidByOthers > 0) {
                    Text("Paid by others: ${money(totals.paidByOthers)}", fontSize = 13.sp, color = paper.ink2, modifier = Modifier.padding(top = 8.dp))
                }
                if (totals.toDecide > 0) {
                    Text("To decide: ${money(totals.toDecide)}", fontSize = 13.sp, color = paper.ink2, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
        if (period != Period.Day && entries.isNotEmpty()) {
            item(key = "chart") {
                PaperCard(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (period == Period.Month) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PaperPill("Bars", !calendarMode, { calendarMode = false })
                                PaperPill("Calendar", calendarMode, { calendarMode = true })
                            }
                        }
                        if (period == Period.Month && calendarMode) {
                            SpendCalendar(
                                month = YearMonth.from(MoneyViews.start(period, anchor)),
                                daily = MoneyViews.dailySpent(entries),
                                today = today,
                                selected = selectedDay,
                                onSelect = { selectedDay = it },
                            )
                        } else {
                            SpendBars(
                                buckets = buckets,
                                period = period,
                                today = today,
                                selected = buckets.indexOfFirst { it.start == selectedDay }.takeIf { it >= 0 },
                                onSelect = { i ->
                                    if (period == Period.Year) {
                                        if (i != null) vm.open(Period.Month, buckets[i].start)
                                    } else {
                                        selectedDay = i?.let { buckets[it].start }
                                    }
                                },
                            )
                        }
                        val sd = selectedDay
                        val picked = buckets.firstOrNull { it.start == sd }
                        val busiest = MoneyViews.busiest(buckets)
                        Text(
                            when {
                                period == Period.Year -> "Tap a month to open it."
                                picked != null -> dayLabel(picked.start.toString()) + " · " + money(picked.spent)
                                sd != null -> dayLabel(sd.toString()) + " · " + money(MoneyViews.dailySpent(entries)[sd] ?: 0.0)
                                busiest != null -> "Busiest: " + dayLabel(busiest.start.toString()) + " · " + money(busiest.spent) + ". Tap a day to look at it."
                                else -> "Tap a day to look at it."
                            },
                            fontSize = 12.5.sp, color = paper.ink2,
                        )
                    }
                }
            }
        }

        if (entries.isEmpty()) {
            item {
                PaperCard(modifier = Modifier.fillMaxWidth()) {
                    Text("Nothing in $title", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = paper.ink)
                    Text("Use the arrows to look at another one.", color = paper.ink2, modifier = Modifier.padding(top = 4.dp))
                }
            }
        } else {
            val shown = selectedDay?.let { d -> entries.filter { it.date == d.toString() } } ?: entries
            if (selectedDay != null) {
                item(key = "showing") {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Showing " + dayLabel(selectedDay.toString()), modifier = Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = paper.ink)
                        PaperButton("Show all", { selectedDay = null }, style = PaperButtonStyle.Ghost, small = true)
                    }
                }
            }

            val cats = MoneyStats.byCategory(shown, KIND_EXPENSE)
            if (cats.isNotEmpty()) {
                item(key = "donut") {
                    val sum = cats.sumOf { it.second }
                    PaperCard(modifier = Modifier.fillMaxWidth()) {
                        MonoLabel("Where it went")
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Donut(cats.map { (id, total) -> argbColor(categories.named(id).color) to total }) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(money(sum), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = paper.ink)
                                    Text("spent", fontSize = 11.sp, color = paper.ink2)
                                }
                            }
                            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                cats.take(8).forEach { (id, total) ->
                                    val category = categories.named(id)
                                    Row(
                                        modifier = Modifier.fillMaxWidth().clickable { jump(id, null) }.padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Box(Modifier.size(10.dp).background(argbColor(category.color), CircleShape))
                                        Text(category.name, modifier = Modifier.weight(1f), fontSize = 14.sp, color = paper.ink, maxLines = 1)
                                        Text(money(total), fontSize = 13.sp, color = paper.ink)
                                        Text("${Math.round(total / sum * 100)}%", fontSize = 12.sp, color = paper.ink2, modifier = Modifier.width(38.dp))
                                    }
                                }
                                if (cats.size > 8) Text("+ ${cats.size - 8} more categories", fontSize = 12.sp, color = paper.ink2)
                                Text("Tap a category to see its entries.", fontSize = 12.sp, color = paper.ink2, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                    }
                }
            }

            val places = MoneyViews.places(shown, KIND_EXPENSE).take(5)
            if (places.isNotEmpty()) {
                item(key = "places") {
                    PaperCard(modifier = Modifier.fillMaxWidth()) {
                        MonoLabel("Top places")
                        Column(modifier = Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            places.forEach { place ->
                                val category = categories.named(place.categoryId)
                                Row(
                                    modifier = Modifier.fillMaxWidth().clickable { jump(null, MoneyViews.placeKey(place.name)) },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    MerchantBadge(place.name, argbColor(category.color), 38.dp)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(place.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = paper.ink, maxLines = 1)
                                        Text(
                                            (if (place.count == 1) "Once" else "${place.count} times") + " · " + category.name,
                                            fontSize = 12.sp, color = paper.ink2, maxLines = 1,
                                        )
                                    }
                                    Text(money(place.total), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = paper.ink)
                                }
                            }
                        }
                    }
                }
            }

            spendingBlock("Where it came from", KIND_INCOME, shown, categories, ::money)
        }
    }
}

/** A heading and one bar per category, for spending or for income. Adds nothing if there is none. */
private fun LazyListScope.spendingBlock(
    heading: String,
    kind: Int,
    entries: List<MoneyEntryEntity>,
    categories: List<MoneyCategoryEntity>,
    format: (Double) -> String,
) {
    val rows = MoneyStats.byCategory(entries, kind)
    if (rows.isEmpty()) return
    val biggest = rows.first().second
    item(key = "h$kind") { MonoLabel(heading) }
    items(rows, key = { "b$kind" + it.first }) { (categoryId, total) ->
        val paper = LocalPaper.current
        val category = categories.named(categoryId)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(category.name, fontSize = 14.sp, color = paper.ink)
                Text(format(total), fontSize = 13.sp, color = paper.ink2)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(paper.surface2),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth((total / biggest).toFloat().coerceIn(0.02f, 1f))
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(argbColor(category.color)),
                )
            }
        }
    }
}
