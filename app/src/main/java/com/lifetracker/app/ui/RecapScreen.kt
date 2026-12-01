package com.lifetracker.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lifetracker.app.data.MoneySettings
import com.lifetracker.app.data.MoneyStats
import com.lifetracker.app.data.RecapMath
import com.lifetracker.app.data.RecapMath.Metric
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperPill
import com.lifetracker.app.ui.theme.PaperSegmented
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** Stats → Recap: a day or a week in a few numbers, each set against your usual (the 7 days before). */
@Composable
fun RecapScreen(onBack: () -> Unit, vm: RecapViewModel = viewModel()) {
    val p = LocalPaper.current
    val context = LocalContext.current
    BackHandler(onBack = onBack)
    LaunchedEffect(Unit) { vm.reload() }

    val anchor by vm.anchor.collectAsState()
    val days by vm.days.collectAsState()
    var period by remember { mutableIntStateOf(0) }
    val week = period == 1
    val today = LocalDate.now()
    val currency = remember { MoneySettings(context).currency }

    val lines = if (week) RecapMath.forWeek(days, anchor) else RecapMath.forDay(days, anchor)
    // Hide what has no data at all, so a phone without a band or a call log does not show empty rows.
    val shown = lines.filter { it.value != null || it.usual != null }
    val (best, worst) = RecapMath.highlights(shown)

    fun valueText(m: Metric, v: Double): String = when (m) {
        Metric.STUDIED, Metric.PHONE, Metric.SLEEP -> formatDuration(v.roundToInt())
        Metric.STEPS -> "%,d".format(v.roundToInt())
        Metric.SPENT -> MoneyStats.format(v, currency)
        Metric.FOOD -> "${v.roundToInt()} kcal"
        Metric.CALLS -> if (week) "%.1f".format(v) else v.roundToInt().toString()
    }

    val title = if (week) {
        val first = anchor.minusDays(6)
        val f = DateTimeFormatter.ofPattern("d MMM")
        first.format(f) + " – " + anchor.format(f)
    } else if (anchor == today) "Today" else anchor.format(DateTimeFormatter.ofPattern("EEEE d MMMM"))
    val step = if (week) 7L else 1L

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { SettingsTop("Recap", "Against your usual: the 7 days before", onBack) }
        item { PaperSegmented(options = listOf("Day", "Week"), selected = period, onSelect = { period = it }) }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PaperPill("‹", false, { vm.setAnchor(anchor.minusDays(step)) })
                Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.ink)
                // Not past today: there is nothing to recap yet.
                PaperPill("›", false, { if (anchor.plusDays(step) <= today) vm.setAnchor(anchor.plusDays(step)) })
            }
        }
        val headline = RecapMath.headline(shown, ::valueText)
        item {
            PaperCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp, shadow = false) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    MonoLabel(if (week) "The week" else "The day")
                    Text(
                        if (headline.isEmpty()) "Nothing recorded for this " + (if (week) "week" else "day") + " yet." else headline,
                        fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = p.ink,
                    )
                    if (best != null) Text("Better than usual: " + best.metric.label + " " + RecapMath.changeText(best), fontSize = 13.sp, color = p.accent)
                    if (worst != null) Text("Worth a look: " + worst.metric.label + " " + RecapMath.changeText(worst), fontSize = 13.sp, color = p.bad)
                }
            }
        }
        shown.forEach { line ->
            item(key = line.metric.name) {
                PaperCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp, shadow = false) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            MonoLabel(line.metric.label + if (week) " · a day" else "")
                            Text(
                                line.value?.let { valueText(line.metric, it) } ?: "–",
                                fontSize = 20.sp, fontWeight = FontWeight.Bold, color = p.ink,
                            )
                            val note = RecapMath.changeText(line)
                            if (note.isNotEmpty()) {
                                val good = RecapMath.isGood(line)
                                Text(
                                    note, fontSize = 12.5.sp,
                                    color = when (good) { true -> p.accent; false -> p.bad; null -> p.ink2 },
                                )
                            } else if (line.value != null) {
                                Text("Nothing to compare with yet", fontSize = 12.sp, color = p.ink2)
                            }
                        }
                        Bars(line.daily)
                    }
                }
            }
        }
        item {
            Text(
                "Usual is the average of the 7 days before, counting only days that had data. Within 5% counts as the same. " +
                    "Phone time and spending are better when lower; the rest when higher.",
                fontSize = 12.sp, color = p.ink2,
            )
        }
    }
}

/** Seven small bars, one per day, oldest first. The last is the day (or the last day of the week); a day with no data is a faint tick. */
@Composable
private fun Bars(values: List<Double?>) {
    val p = LocalPaper.current
    val top = values.filterNotNull().maxOrNull()?.takeIf { it > 0 } ?: 1.0
    Row(
        modifier = Modifier.height(40.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        values.forEachIndexed { i, v ->
            val h = if (v == null) 2.dp else (4 + 36 * (v / top)).dp
            Box(
                Modifier
                    .width(7.dp)
                    .height(h)
                    .background(if (v == null) p.line else if (i == values.lastIndex) p.ink else p.ink2),
            )
        }
    }
}
