package com.lifetracker.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lifetracker.app.R
import com.lifetracker.app.data.KIND_EXPENSE
import com.lifetracker.app.data.KIND_INCOME
import com.lifetracker.app.data.MoneyCategoryEntity
import com.lifetracker.app.data.MoneyEntryEntity
import com.lifetracker.app.data.MoneyStats
import com.lifetracker.app.data.MoneyViews
import com.lifetracker.app.data.Period
import com.lifetracker.app.data.StatsPoint
import com.lifetracker.app.data.StatsScope
import com.lifetracker.app.data.StatsSeries
import com.lifetracker.app.data.StatsType
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperDialog
import com.lifetracker.app.ui.theme.PaperPill
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val CARD = RoundedCornerShape(23.dp)

/** Two or more equal cells on a soft track; the chosen one is a raised pill. BeeCount's compact tabs. */
@Composable
internal fun BcCompactTabs(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    trackHeight: Dp,
    fontSize: TextUnit,
    pill: Color,
    modifier: Modifier = Modifier,
) {
    val p = LocalPaper.current
    Row(
        modifier = modifier.fillMaxWidth().height(trackHeight).clip(RoundedCornerShape(11.dp)).background(p.surface2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 2.dp)
                    .height(trackHeight - 4.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (on) pill else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelect(i) }
                    .padding(horizontal = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, fontSize = fontSize, color = if (on) p.ink else p.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun BcCard(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(18.dp), content: @Composable () -> Unit) {
    Column(modifier = modifier.fillMaxWidth().clip(CARD).background(LocalPaper.current.surface).padding(padding)) { content() }
}

private fun percent(value: Double): String = String.format(Locale.US, "%.1f%%", value)

/**
 * BeeCount's Stats tab: Day / Week / Month / Year / All, a summary card, a trend of columns, the category share and the
 * category ranking. Tap a category or a place to see its entries on the Home tab.
 */
@Composable
fun BcStatsScreen(
    onShowEntries: () -> Unit,
    onManageCategories: () -> Unit,
    bottomPadding: Dp,
    /** True when the app already leaves room for the status bar (the Stats overview opens this inside its own page). */
    insetsHandled: Boolean = false,
    vm: MoneyViewModel = viewModel(),
) {
    val p = LocalPaper.current
    val period by vm.period.collectAsState()
    val anchor by vm.anchor.collectAsState()
    val periodEntries by vm.entries.collectAsState()
    val previous by vm.previousEntries.collectAsState()
    val all by vm.allEntries.collectAsState()
    val categories by vm.categories.collectAsState()
    val currency by vm.currency.collectAsState()
    val today = remember { LocalDate.now() }
    val pickDate = rememberDatePicker()

    var scopeIndex by rememberSaveable { mutableIntStateOf(StatsScope.Month.ordinal) }
    var typeIndex by rememberSaveable { mutableIntStateOf(StatsType.Expense.ordinal) }
    val scope = StatsScope.entries[scopeIndex]
    val type = StatsType.entries[typeIndex]
    var calendarMode by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    var picked by remember(scope, anchor) { mutableStateOf<LocalDate?>(null) }
    var shareIndex by remember(scope, anchor, type) { mutableIntStateOf(0) }
    var expandAll by remember(scope, anchor, type) { mutableStateOf(false) }
    var openFamily by remember(scope, anchor, type) { mutableStateOf<String?>(null) }

    // The ViewModel shows one period at a time; switching the tab picks which one.
    androidx.compose.runtime.LaunchedEffect(scope) { StatsSeries.period(scope)?.let(vm::setPeriod) }
    val ready = scope == StatsScope.All || StatsSeries.period(scope) == period

    val entries = if (scope == StatsScope.All) all else if (ready) periodEntries else emptyList()
    val points = remember(scope, anchor, entries, type, today) { StatsSeries.points(scope, anchor, entries, type, today) }
    val total = StatsSeries.total(entries, type)
    val count = StatsSeries.count(entries, type)
    val average = if (scope == StatsScope.Day) (if (count == 0) 0.0 else total / count) else StatsSeries.average(points)
    fun money(v: Double) = MoneyStats.format(v, currency)

    val periodLabel = when (scope) {
        StatsScope.Day, StatsScope.Week -> MoneyViews.title(StatsSeries.period(scope) ?: Period.Day, anchor, today)
        StatsScope.Month -> anchor.format(DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH))
        StatsScope.Year -> anchor.year.toString()
        StatsScope.All -> "All time"
    }
    val currentPeriod = StatsSeries.period(scope)
    val isLatest = currentPeriod == null || !MoneyViews.start(currentPeriod, anchor).isBefore(MoneyViews.start(currentPeriod, today))

    // Tapping a column narrows the cards below to that day (Week and Month only).
    val shown = remember(entries, picked, scope) {
        val day = picked
        if (day != null && (scope == StatsScope.Week || scope == StatsScope.Month)) entries.filter { it.date == day.toString() } else entries
    }

    fun jump(categoryId: String?, placeKey: String?, also: List<String> = emptyList()) {
        val day = picked?.takeIf { scope == StatsScope.Week || scope == StatsScope.Month }
        val jump = when {
            day != null -> MoneyJump(categoryId, placeKey, day.toString(), day.plusDays(1).toString(), dayLabel(day.toString()), also)
            currentPeriod != null -> MoneyJump(
                categoryId, placeKey, MoneyViews.start(currentPeriod, anchor).toString(),
                MoneyViews.endExclusive(currentPeriod, anchor).toString(), periodLabel, also,
            )
            else -> MoneyJump(categoryId, placeKey, "0000-01-01", "9999-12-31", periodLabel, also)
        }
        MoneyJumps.send(jump)
        onShowEntries()
    }

    val kind = if (type == StatsType.Income) KIND_INCOME else KIND_EXPENSE
    val families = remember(shown, kind, categories, type) {
        if (type == StatsType.Balance) emptyList() else StatsSeries.families(shown, kind, categories)
    }
    val familiesTotal = families.sumOf { it.total }

    LazyColumn(
        modifier = if (insetsHandled) Modifier.fillMaxSize() else Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 1.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Stats", fontSize = 23.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
            }
        }
        item {
            BcCompactTabs(
                StatsScope.entries.map { it.label }, scopeIndex, { scopeIndex = it },
                trackHeight = 35.dp, fontSize = 13.sp, pill = p.surface, modifier = Modifier.padding(horizontal = 3.dp),
            )
        }
        item {
            BcCard(padding = PaddingValues(start = 18.dp, top = 16.dp, end = 18.dp, bottom = 17.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp)
                            .clickable(enabled = scope != StatsScope.All, role = Role.Button) {
                                if (scope == StatsScope.Day || scope == StatsScope.Week) {
                                    pickDate(anchor) { vm.open(currentPeriod ?: Period.Day, it) }
                                } else showPicker = true
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(periodLabel, fontSize = 12.sp, color = p.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (scope != StatsScope.All) {
                            Spacer(Modifier.width(3.dp))
                            PaperIcon(R.drawable.lc_chevron_down, size = 12.dp, tint = p.ink)
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    BcCompactTabs(
                        StatsType.entries.map { it.label }, typeIndex, { typeIndex = it },
                        trackHeight = 29.dp, fontSize = 11.sp, pill = p.bg, modifier = Modifier.width(168.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text("Total ${type.label}", fontSize = 11.sp, color = p.ink2, maxLines = 1)
                Spacer(Modifier.height(3.dp))
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontSize = 24.sp)) { append((if (total < 0) "-" else "") + currency) }
                        append(MoneyStats.trimmed(total, currency))
                    },
                    fontSize = 37.sp, fontWeight = FontWeight.SemiBold, lineHeight = 44.sp, letterSpacing = (-1).sp,
                    maxLines = 1, softWrap = false, color = if (total < 0) p.bad else p.ink,
                )
                if (type == StatsType.Expense && currentPeriod != null) {
                    val change = MoneyViews.change(total, MoneyStats.totals(previous).spent)
                    if (change != null) {
                        val said = MoneyViews.changeText(change)
                        Text(
                            if (said == "no change") "About the same as ${MoneyViews.previousWord(currentPeriod)}" else "$said vs ${MoneyViews.previousWord(currentPeriod)}",
                            fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                            color = when {
                                change > 0.005 -> p.bad
                                change < -0.005 -> p.accent
                                else -> p.ink2
                            },
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Record Count", fontSize = 10.sp, color = p.ink2)
                        Text(count.toString(), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        val label = when (scope) {
                            StatsScope.Day -> "Average entry"
                            StatsScope.Week, StatsScope.Month -> "Daily Avg ${type.label}"
                            StatsScope.Year -> "Monthly Avg ${type.label}"
                            StatsScope.All -> "Overall Avg ${type.label}"
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable(enabled = scope != StatsScope.Day) { showInfo = true },
                        ) {
                            Text(label, fontSize = 10.sp, color = p.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            if (scope != StatsScope.Day) {
                                Spacer(Modifier.width(4.dp))
                                PaperIcon(R.drawable.lc_info, size = 11.dp, tint = p.ink2)
                            }
                        }
                        Text(money(average), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.ink, maxLines = 1)
                    }
                }
                val totals = MoneyStats.totals(entries)
                if (type == StatsType.Expense && (totals.paidByOthers > 0 || totals.toDecide > 0)) {
                    Spacer(Modifier.height(12.dp))
                    if (totals.paidByOthers > 0) Text("Paid by others " + money(totals.paidByOthers), fontSize = 10.sp, color = p.ink2)
                    if (totals.toDecide > 0) Text("To decide " + money(totals.toDecide), fontSize = 10.sp, color = p.ink2)
                }
            }
        }

        if (entries.isEmpty()) {
            item {
                BcCard(padding = PaddingValues(16.dp)) {
                    Column(modifier = Modifier.fillMaxWidth().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        PaperIcon(R.drawable.lc_receipt_text, size = 36.dp, tint = p.ink2)
                        Spacer(Modifier.height(12.dp))
                        Text("No data", fontSize = 16.sp, color = p.ink)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Choose another period or use the tabs above to switch between expenses, income and balance.",
                            fontSize = 12.sp, color = p.ink2, textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(12.dp))
                        val next = StatsType.entries[(typeIndex + 1) % StatsType.entries.size]
                        PaperButton("Switch to ${next.label}", { typeIndex = next.ordinal }, small = true)
                    }
                }
            }
            if (scope != StatsScope.All) item { BcPeriodNav(scope, isLatest, { vm.shift(-1) }, { vm.shift(1) }, "Use the arrows to look at another one.") }
        } else {
            if (scope == StatsScope.Day) {
                item { BcPeriodNav(scope, isLatest, { vm.shift(-1) }, { vm.shift(1) }, "Tap the date above to pick another day") }
            } else if (points.isNotEmpty()) {
                item(key = "trend") {
                    BcCard(padding = PaddingValues(start = 17.dp, top = 18.dp, end = 17.dp, bottom = 9.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${type.label} trend", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink, modifier = Modifier.weight(1f))
                            if (scope == StatsScope.Month && type == StatsType.Expense) {
                                Text(
                                    if (calendarMode) "Bars" else "Calendar", fontSize = 10.sp, color = p.ink2,
                                    modifier = Modifier.clickable { calendarMode = !calendarMode }.padding(4.dp),
                                )
                            } else {
                                Text("Unit: $currency", fontSize = 10.sp, color = p.ink2)
                            }
                        }
                        Spacer(Modifier.height(15.dp))
                        if (scope == StatsScope.Month && type == StatsType.Expense && calendarMode) {
                            SpendCalendar(
                                month = java.time.YearMonth.from(MoneyViews.start(Period.Month, anchor)),
                                daily = MoneyViews.dailySpent(entries),
                                today = today,
                                selected = picked,
                                onSelect = { picked = it },
                            )
                        } else {
                            BcTrendChart(
                                points = points,
                                mean = average,
                                selected = points.indexOfFirst { it.start == picked }.takeIf { it >= 0 },
                                avgLabel = (if (scope == StatsScope.Year) "Monthly Avg " else if (scope == StatsScope.All) "Overall Avg " else "Daily Avg ") + money(average),
                                money = ::money,
                                onSelect = { i -> picked = i?.let { points[it].start } },
                                onAverage = { showInfo = true },
                            )
                        }
                        Spacer(Modifier.height(5.dp))
                        BcTrendFooter(
                            showArrows = scope != StatsScope.All, nextEnabled = !isLatest,
                            onPrev = { vm.shift(-1) }, onNext = { vm.shift(1) }, hint = "Tap a column to see its amount",
                        )
                    }
                }
            }

            if (type == StatsType.Balance) {
                item(key = "balance") {
                    val totals = MoneyStats.totals(entries)
                    BcCard {
                        Text("Income and expenses", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                        Spacer(Modifier.height(15.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            listOf("Income" to totals.income, "Expense" to totals.spent).forEach { (label, v) ->
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(p.surface2)
                                        .clickable { typeIndex = if (label == "Income") StatsType.Income.ordinal else StatsType.Expense.ordinal }
                                        .padding(12.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(label, fontSize = 10.sp, color = p.ink2)
                                        Spacer(Modifier.width(2.dp))
                                        PaperIcon(R.drawable.lc_chevron_right, size = 12.dp, tint = p.ink2)
                                    }
                                    Spacer(Modifier.height(7.dp))
                                    Text(money(v), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = p.ink, maxLines = 1)
                                }
                            }
                        }
                        Spacer(Modifier.height(11.dp))
                        Text("Balance = income − expenses", fontSize = 10.sp, color = p.ink2, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                    }
                }
            } else {
                if (families.isNotEmpty() && familiesTotal > 0) {
                    item(key = "share") {
                        val rows = remember(families) {
                            val top = families.take(3).map { it.id to it.total }
                            val rest = families.drop(3).sumOf { it.total }
                            if (families.size > 3) top + ("" to rest) else top
                        }
                        val selected = shareIndex.coerceIn(0, rows.size - 1)
                        BcCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Category share", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink, modifier = Modifier.weight(1f))
                                Row(
                                    modifier = Modifier.clickable(onClick = onManageCategories).padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Category Management", fontSize = 10.sp, color = p.ink2)
                                    PaperIcon(R.drawable.lc_chevron_right, size = 12.dp, tint = p.ink2)
                                }
                            }
                            Spacer(Modifier.height(16.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val fraction = (rows[selected].second / familiesTotal).toFloat()
                                val name = if (rows[selected].first.isEmpty()) "Other categories" else categories.named(rows[selected].first).name
                                BcDonut(fraction, name, percent(fraction * 100.0))
                                Spacer(Modifier.width(19.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    rows.forEachIndexed { i, (id, v) ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 32.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable { shareIndex = i },
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Box(Modifier.size(5.dp).background(if (i == selected) p.sun else p.ink2.copy(alpha = 0.25f), CircleShape))
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                if (id.isEmpty()) "Other categories" else categories.named(id).name,
                                                fontSize = 11.sp, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(percent(v / familiesTotal * 100.0), fontSize = 11.sp, fontWeight = FontWeight.Medium, color = p.ink)
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "Tap a category to view its share of the total", fontSize = 9.sp, color = p.ink2,
                                modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
                if (families.isNotEmpty()) {
                    item(key = "ranking") {
                        BcCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Category Ranking", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink, modifier = Modifier.weight(1f))
                                Text("Sorted by amount", fontSize = 10.sp, color = p.ink2)
                            }
                            Spacer(Modifier.height(16.dp))
                            val visible = if (expandAll) families else families.take(4)
                            visible.forEachIndexed { i, family ->
                                if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(p.line.copy(alpha = 0.5f)))
                                val category = categories.named(family.id)
                                val open = openFamily == family.id
                                val hasKids = family.children.isNotEmpty()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 66.dp)
                                        .clickable { jump(family.id, null, family.children.map { it.first }) },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(Modifier.size(width = 38.dp, height = 44.dp), contentAlignment = Alignment.CenterStart) {
                                        Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(p.surface2), contentAlignment = Alignment.Center) {
                                            IconGlyph(category.icon, p.ink, 18.dp, fallback = category.name)
                                        }
                                    }
                                    Spacer(Modifier.width(7.dp))
                                    Column(modifier = Modifier.weight(1f).padding(vertical = 11.dp)) {
                                        Row {
                                            Text(category.name, fontSize = 12.sp, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                            Spacer(Modifier.width(9.dp))
                                            Text(MoneyStats.trimmed(family.total, currency), fontSize = 12.sp, color = p.ink, maxLines = 1)
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(p.surface2)) {
                                            Box(
                                                Modifier
                                                    .fillMaxWidth((family.total / familiesTotal).toFloat().coerceIn(0.01f, 1f))
                                                    .height(3.dp)
                                                    .background(p.sun),
                                            )
                                        }
                                    }
                                    Text(percent(family.total / familiesTotal * 100.0), fontSize = 10.sp, color = p.ink2, modifier = Modifier.padding(start = 6.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(width = 27.dp, height = 44.dp)
                                            .clickable { if (hasKids) openFamily = if (open) null else family.id else jump(family.id, null) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        PaperIcon(
                                            if (!hasKids) R.drawable.lc_chevron_right else if (open) R.drawable.lc_chevron_up else R.drawable.lc_chevron_down,
                                            size = 14.dp, tint = p.ink2,
                                        )
                                    }
                                }
                                if (open) {
                                    Column(modifier = Modifier.padding(start = 37.dp, bottom = 10.dp)) {
                                        family.children.forEach { (childId, v) ->
                                            val child = categories.named(childId)
                                            Row(
                                                modifier = Modifier.fillMaxWidth().heightIn(min = 43.dp).clickable { jump(childId, null) },
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Box(Modifier.size(28.dp).clip(RoundedCornerShape(10.dp)).background(p.surface2), contentAlignment = Alignment.Center) {
                                                    IconGlyph(child.icon, p.ink, 15.dp, fallback = child.name)
                                                }
                                                Spacer(Modifier.width(8.dp))
                                                Text(child.name, fontSize = 11.sp, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                                Spacer(Modifier.width(6.dp))
                                                Text(MoneyStats.trimmed(v, currency), fontSize = 11.sp, color = p.ink)
                                                Spacer(Modifier.width(5.dp))
                                                PaperIcon(R.drawable.lc_chevron_right, size = 12.dp, tint = p.ink2)
                                            }
                                        }
                                    }
                                }
                            }
                            if (families.size > 4) {
                                Text(
                                    if (expandAll) "Collapse categories" else "All ${families.size} categories",
                                    fontSize = 11.sp, color = p.ink2,
                                    modifier = Modifier.fillMaxWidth().clickable { expandAll = !expandAll }.padding(top = 10.dp, bottom = 2.dp),
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
                val places = if (type == StatsType.Expense) MoneyViews.places(shown, KIND_EXPENSE).take(5) else emptyList()
                if (places.isNotEmpty()) {
                    item(key = "places") {
                        BcCard {
                            Text("Top places", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                            Spacer(Modifier.height(12.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                places.forEach { place ->
                                    val category = categories.named(place.categoryId)
                                    Row(
                                        modifier = Modifier.fillMaxWidth().clickable { jump(null, MoneyViews.placeKey(place.name)) },
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        MerchantBadge(place.name, argbColor(category.color), 38.dp)
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(place.name, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = p.ink, maxLines = 1)
                                            Text(
                                                (if (place.count == 1) "Once" else "${place.count} times") + " · " + category.name,
                                                fontSize = 10.sp, color = p.ink2, maxLines = 1,
                                            )
                                        }
                                        Text(MoneyStats.trimmed(place.total, currency), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = p.ink)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showInfo) {
        val unit = when (scope) {
            StatsScope.Year -> "months"
            StatsScope.All -> "years"
            else -> "days"
        }
        PaperDialog(
            title = "How the average is calculated",
            onDismiss = { showInfo = false },
            confirmText = "Got it",
            onConfirm = { showInfo = false },
            dismissText = "Close",
        ) {
            Text(
                "${money(points.sumOf { it.value })} ÷ ${points.size} $unit = ${money(average)}",
                fontSize = 14.sp, color = p.ink,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.surface2).padding(16.dp),
            )
            Text(
                when (scope) {
                    StatsScope.Year -> "Uses elapsed months in this year, including months without entries. Future months are excluded."
                    StatsScope.All -> "Uses the years spanned by your entries, including years without entries. Future years are excluded."
                    else -> "Uses elapsed days in this period, including days without entries. Future dates are excluded."
                },
                fontSize = 12.sp, color = p.ink2,
            )
        }
    }
    if (showPicker) {
        BcPeriodDialog(
            year = scope == StatsScope.Year, anchor = anchor, today = today,
            onPick = { date -> vm.open(if (scope == StatsScope.Year) Period.Year else Period.Month, date); showPicker = false },
            onDismiss = { showPicker = false },
        )
    }
}

/** The ‹ › row on its own, for the Day tab (no columns to draw) and for empty periods. */
@Composable
private fun BcPeriodNav(scope: StatsScope, isLatest: Boolean, onPrev: () -> Unit, onNext: () -> Unit, hint: String) {
    BcCard(padding = PaddingValues(start = 17.dp, top = 9.dp, end = 17.dp, bottom = 9.dp)) {
        BcTrendFooter(showArrows = scope != StatsScope.All, nextEnabled = !isLatest, onPrev = onPrev, onNext = onNext, hint = hint)
    }
}

@Composable
private fun BcTrendFooter(showArrows: Boolean, nextEnabled: Boolean, onPrev: () -> Unit, onNext: () -> Unit, hint: String) {
    val p = LocalPaper.current
    Row(modifier = Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
        if (showArrows) {
            Box(Modifier.size(width = 36.dp, height = 32.dp).clickable(onClick = onPrev), contentAlignment = Alignment.Center) {
                PaperIcon(R.drawable.lc_chevron_left, size = 12.dp, tint = p.ink)
            }
        }
        Text(hint, fontSize = 9.sp, color = p.ink2, textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.weight(1f).padding(horizontal = 4.dp))
        if (showArrows) {
            Row(
                modifier = Modifier.heightIn(min = 32.dp).clickable(enabled = nextEnabled, onClick = onNext).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Next period", fontSize = 10.sp, color = p.ink)
                PaperIcon(R.drawable.lc_chevron_right, size = 12.dp, tint = if (nextEnabled) p.ink else p.ink2.copy(alpha = 0.4f))
            }
        }
    }
}

/**
 * The columns. Heights come from [StatsSeries.yRange]; the dashed line is the average; the last column (or the tapped one)
 * is solid and the rest are faint. Tap a column to see its amount, tap it again to let go.
 */
@Composable
private fun BcTrendChart(
    points: List<StatsPoint>,
    mean: Double,
    selected: Int?,
    avgLabel: String,
    money: (Double) -> String,
    onSelect: (Int?) -> Unit,
    onAverage: () -> Unit,
) {
    val p = LocalPaper.current
    val n = points.size
    val plotH = 145f
    val (lo, hi) = StatsSeries.yRange(points.map { it.value }, mean)
    fun y(v: Double): Float = 12f + ((hi - v) / (hi - lo)).toFloat() * (plotH - 22f)
    val hasNegative = points.any { it.value < 0 }
    val highlight = selected ?: (n - 1)

    BoxWithConstraints(modifier = Modifier.fillMaxWidth().height(plotH.dp)) {
        val widthDp = maxWidth.value
        Canvas(
            modifier = Modifier.fillMaxSize().pointerInput(points, selected) {
                detectTapGestures { offset ->
                    val slot = size.width / n.toFloat()
                    val i = (offset.x / slot).toInt().coerceIn(0, n - 1)
                    onSelect(if (selected == i) null else i)
                }
            },
        ) {
            val d = density
            val slot = size.width / n
            val barW = minOf(23f * d, slot * 0.62f)
            val zeroY = y(0.0) * d
            if (hasNegative) {
                drawLine(p.line, Offset(0f, zeroY), Offset(size.width, zeroY), strokeWidth = d)
            }
            points.forEachIndexed { i, pt ->
                val v = if (pt.value.isFinite()) pt.value else 0.0
                val top = if (v >= 0) y(v) * d else zeroY
                val h = maxOf(1.5f * d, kotlin.math.abs(zeroY - y(v) * d))
                val alpha = if (i == highlight) 1f else if (v < 0) 0.35f else 0.18f
                drawRoundRect(
                    color = p.sun.copy(alpha = alpha),
                    topLeft = Offset(i * slot + (slot - barW) / 2f, top),
                    size = Size(barW, h),
                    cornerRadius = CornerRadius(3f * d, 3f * d),
                )
            }
            val my = y(mean) * d
            drawLine(
                color = p.ink2.copy(alpha = 0.65f),
                start = Offset(0f, my), end = Offset(size.width, my), strokeWidth = d,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.5f * d, 3.5f * d)),
            )
        }
        val labelTop = (y(mean) - 18f).coerceIn(0f, plotH - 24f)
        Text(
            avgLabel, fontSize = 9.sp, color = p.ink2, maxLines = 1,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(y = labelTop.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(p.surface.copy(alpha = 0.94f))
                .clickable(onClick = onAverage)
                .padding(horizontal = 4.dp, vertical = 5.dp),
        )
        if (selected != null && selected in points.indices) {
            val slotDp = widthDp / n
            val left = ((selected + 0.5f) * slotDp - 62f).coerceIn(0f, maxOf(0f, widthDp - 124f))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .offset(x = left.dp, y = (-10).dp)
                    .widthIn(max = 124.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(Color(0xFF30343A))
                    .padding(horizontal = 9.dp, vertical = 7.dp),
            ) {
                Text(points[selected].label, fontSize = 10.sp, color = Color.White, textAlign = TextAlign.Center)
                Text(money(points[selected].value), fontSize = 10.sp, color = Color.White, textAlign = TextAlign.Center, maxLines = 1)
            }
        }
    }
    Spacer(Modifier.height(7.dp))
    val ticks = listOf(0, (n - 1) / 2, n - 1).distinct()
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = if (ticks.size == 1) Arrangement.Center else Arrangement.SpaceBetween) {
        ticks.forEach { Text(points[it].label, fontSize = 9.sp, color = p.ink2) }
    }
}

/** The ring with one highlighted wedge, and what it is in the middle. */
@Composable
private fun BcDonut(fraction: Float, name: String, percentText: String) {
    val p = LocalPaper.current
    Box(modifier = Modifier.size(132.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val d = size.minDimension
            val stroke = 0.114f * d
            val inset = 0.106f * d
            val box = Size(d - 2 * inset, d - 2 * inset)
            drawArc(p.surface2, 0f, 360f, false, Offset(inset, inset), box, style = Stroke(stroke))
            drawArc(p.sun, -90f, 360f * fraction.coerceIn(0f, 1f), false, Offset(inset, inset), box, style = Stroke(stroke))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.widthIn(max = 80.dp)) {
            Text(name, fontSize = 10.sp, color = p.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Text(percentText, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = p.ink, maxLines = 1, softWrap = false)
        }
    }
}

/** Pick a month (and year), or just a year. Nothing in the future. */
@Composable
private fun BcPeriodDialog(year: Boolean, anchor: LocalDate, today: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    var y by remember { mutableIntStateOf(anchor.year) }
    var m by remember { mutableIntStateOf(anchor.monthValue) }
    val lastMonth = if (y == today.year) today.monthValue else 12
    PaperDialog(
        title = "Select date",
        onDismiss = onDismiss,
        confirmText = "Confirm",
        onConfirm = { onPick(LocalDate.of(y, if (year) 1 else m.coerceAtMost(lastMonth), 1)) },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperButton("‹", { y -= 1 }, style = PaperButtonStyle.Ghost, small = true)
            Text(y.toString(), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = LocalPaper.current.ink, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
            PaperButton("›", { if (y < today.year) y += 1 }, style = PaperButtonStyle.Ghost, small = true)
        }
        if (!year) {
            ChipFlow {
                (1..lastMonth).forEach { month ->
                    PaperPill(
                        java.time.Month.of(month).getDisplayName(java.time.format.TextStyle.SHORT, Locale.ENGLISH),
                        m == month, { m = month },
                    )
                }
            }
        }
    }
}
