package com.lifetracker.app.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.timeline.CategoryRules
import com.lifetracker.app.timeline.DayEdit
import com.lifetracker.app.timeline.DayEdits
import com.lifetracker.app.timeline.DayModel
import com.lifetracker.app.timeline.Segment
import com.lifetracker.app.timeline.Stats
import com.lifetracker.app.timeline.StatsMath
import com.lifetracker.app.timeline.Total
import com.lifetracker.app.tracking.Block
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperSegmented
import com.lifetracker.app.ui.theme.Wobble
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val RANGE_DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

/** The ready-made lengths, in days. Zero is "your own dates". */
private val LENGTHS = listOf("Day" to 1L, "7 days" to 7L, "30 days" to 30L, "90 days" to 90L, "Own" to 0L)

private class Days(val from: LocalDate, val to: LocalDate, val now: List<Pair<LocalDate, List<Segment>>>, val before: List<Pair<LocalDate, List<Segment>>>, val error: String?)

/** Totals for a day or any range of days, with the changes made on Timeline taken into account. */
@Composable
fun StatsPage(
    loadDay: suspend (LocalDate, Block?) -> List<Segment>,
    now: Block?,
    modifier: Modifier = Modifier,
    rules: CategoryRules = CategoryRules(),
    edits: List<DayEdit> = emptyList(),
    today: () -> LocalDate = LocalDate::now,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    val p = LocalPaper.current
    val todayDate = today()
    var choice by remember { mutableStateOf(1) }
    // Null follows "today", so a window left open over midnight moves on by itself.
    var end by remember { mutableStateOf<LocalDate?>(null) }
    var own by remember { mutableStateOf<Pair<LocalDate, LocalDate>?>(null) }
    val length = LENGTHS[choice].second
    val to = if (length == 0L) own?.second ?: todayDate else end ?: todayDate
    val from = if (length == 0L) own?.first ?: todayDate.minusDays(13) else to.minusDays(length - 1)

    var loaded by remember { mutableStateOf<Days?>(null) }
    LaunchedEffect(from, to, (now?.durationMs ?: 0) / 60_000) {
        suspend fun read(dates: List<LocalDate>) = dates.map { it to loadDay(it, now.takeIf { _ -> it == todayDate }) }
        loaded = try {
            val (beforeFrom, beforeTo) = StatsMath.before(from, to)
            Days(from, to, read(StatsMath.dates(from, to)), read(StatsMath.dates(beforeFrom, beforeTo)), null)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Days(from, to, emptyList(), emptyList(), e.message ?: e.javaClass.simpleName)
        }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PaperSegmented(LENGTHS.map { it.first }, choice, { choice = it })
        if (length == 0L) {
            OwnDates(from, to, todayDate) { own = it }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val words = if (from == to) from.format(RANGE_DATE) else "${from.format(RANGE_DATE)} to ${to.format(RANGE_DATE)}"
            Text(words, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = p.ink, modifier = Modifier.testTag("stats-range"))
            if (length != 0L) {
                PaperButton("‹ Earlier", { end = to.minusDays(length) }, Modifier.testTag("stats-prev"), style = PaperButtonStyle.Ghost, small = true)
                PaperButton(
                    "Later ›",
                    { end = to.plusDays(length).takeIf { it.isBefore(todayDate) } },
                    Modifier.testTag("stats-next"), style = PaperButtonStyle.Ghost, small = true, enabled = to != todayDate,
                )
            }
        }

        val days = loaded?.takeIf { it.from == from && it.to == to }
        if (days == null) return@Column
        days.error?.let { Text("Could not read these days: $it", fontSize = 13.sp, color = p.bad) }
        val stats = StatsMath.build(days.now.map { (d, list) -> d to DayEdits.apply(list, edits) }, rules)
        WithPhoneCard(StatsMath.dates(from, to), stats.totalMs)
        if (stats.totalMs == 0L) {
            PaperCard(Modifier.fillMaxWidth(), shadow = false) {
                Text("Nothing was recorded in these days.", fontSize = 13.sp, color = p.ink2, modifier = Modifier.testTag("stats-empty"))
            }
            return@Column
        }
        val earlier = days.before.sumOf { (_, list) -> DayEdits.apply(list, edits).sumOf { it.durationMs } }
        Summary(stats, StatsMath.change(stats.totalMs, earlier), ChronoUnit.DAYS.between(from, to) + 1, zone)
        if (stats.bars.size > 1) Trend(stats)
        CategoriesCard(stats.categories, stats.totalMs)
        TopCard("Programs", stats.programs, stats.totalMs, "stats-program")
        if (stats.sites.isNotEmpty()) TopCard("Websites", stats.sites, stats.totalMs, "stats-site")
    }
}

/** Time on the phone in the same days, and the two added. Left out until the phone has sent something for them. */
@Composable
private fun WithPhoneCard(dates: List<LocalDate>, computerMs: Long) {
    val phone = LocalPhoneDays.current ?: return
    val minutes = dates.map { phone[it.toString()]?.activeMinutes ?: 0 }
    val phoneMs = minutes.sum() * 60_000L
    if (phoneMs == 0L) return
    val p = LocalPaper.current
    PaperCard(Modifier.fillMaxWidth()) {
        Text("With your phone", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Figure("On the computer", TrackingText.duration(computerMs), "stats-both-computer")
            Figure("On the phone", TrackingText.duration(phoneMs), "stats-both-phone")
            Figure("Together", TrackingText.duration(computerMs + phoneMs), "stats-both")
        }
        if (dates.size > 1) {
            Spacer(Modifier.height(6.dp))
            Text("The phone sent time for ${minutes.count { it > 0 }} of these ${dates.size} days.", fontSize = 11.sp, color = p.ink2)
        }
    }
}

@Composable
private fun Summary(stats: Stats, change: Int?, length: Long, zone: ZoneId) {
    val p = LocalPaper.current
    PaperCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Figure("On the computer", TrackingText.duration(stats.totalMs), "stats-total")
            if (length > 1) {
                Figure("Days used", "${stats.daysUsed} of $length", "stats-days")
                Figure("On a day used", TrackingText.duration(stats.perDayMs), "stats-average")
            }
        }
        if (change != null) {
            Spacer(Modifier.height(8.dp))
            val before = if (length == 1L) "the day before" else "the $length days before"
            val words = when {
                change > 0 -> "$change% more than $before."
                change < 0 -> "${-change}% less than $before."
                else -> "The same as $before."
            }
            Text(words, fontSize = 13.sp, color = p.ink2, modifier = Modifier.testTag("stats-change"))
        }
        Spacer(Modifier.height(12.dp))
        Text("Longest focus stretch", fontSize = 12.sp, color = p.ink2)
        val focus = stats.longestFocus
        Text(
            if (focus == null) {
                "None yet."
            } else {
                val day = java.time.Instant.ofEpochMilli(focus.startMs).atZone(zone).toLocalDate()
                "${TrackingText.duration(focus.focusMs)}, ${day.format(RANGE_DATE)}, ${DayModel.clock(focus.startMs, zone)} to ${DayModel.clock(focus.endMs, zone)}"
            },
            fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.ink, modifier = Modifier.testTag("stats-focus"),
        )
        Text("Work, Study, Reading and Creative; a break of up to 5 minutes does not end it.", fontSize = 11.sp, color = p.ink2)
    }
}

@Composable
private fun Figure(label: String, value: String, tag: String) {
    val p = LocalPaper.current
    Column {
        Text(label, fontSize = 12.sp, color = p.ink2)
        Text(value, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = p.ink, modifier = Modifier.testTag(tag))
    }
}

@Composable
private fun Trend(stats: Stats) {
    val p = LocalPaper.current
    val most = stats.bars.maxOf { it.ms }.coerceAtLeast(1)
    PaperCard(Modifier.fillMaxWidth()) {
        Text(if (stats.weekly) "Each week" else "Each day", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        Text("Tallest: ${TrackingText.duration(most)}", fontSize = 12.sp, color = p.ink2)
        Spacer(Modifier.height(8.dp))
        Canvas(Modifier.fillMaxWidth().height(90.dp).testTag("stats-trend")) {
            val slot = size.width / stats.bars.size
            stats.bars.forEachIndexed { i, bar ->
                val h = size.height * (bar.ms.toFloat() / most)
                drawRect(p.ink, Offset(i * slot + slot * 0.15f, size.height - h), Size(slot * 0.7f, h))
            }
            drawLine(p.pen, Offset(0f, size.height), Offset(size.width, size.height))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stats.bars.first().from.format(RANGE_DATE), fontSize = 11.sp, color = p.ink2)
            Text(stats.bars.last().from.format(RANGE_DATE), fontSize = 11.sp, color = p.ink2)
        }
    }
}

@Composable
private fun TopCard(title: String, totals: List<Total>, total: Long, tag: String) {
    val p = LocalPaper.current
    PaperCard(Modifier.fillMaxWidth()) {
        Text("Top ${title.lowercase()}", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            totals.take(10).forEach { TotalRow(it.name, it.ms, total, null, false, "$tag-${it.name}") }
        }
        if (totals.size > 10) Text("and ${totals.size - 10} more", fontSize = 12.sp, color = p.ink2)
    }
}

/** Two dates typed as 2026-12-23, and a button to use them. */
@Composable
private fun OwnDates(from: LocalDate, to: LocalDate, today: LocalDate, use: (Pair<LocalDate, LocalDate>) -> Unit) {
    val p = LocalPaper.current
    var first by remember { mutableStateOf(from.toString()) }
    var last by remember { mutableStateOf(to.toString()) }
    var wrong by remember { mutableStateOf(false) }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("From", fontSize = 13.sp, color = p.ink)
            DateBox(first, "stats-from") { first = it }
            Text("to", fontSize = 13.sp, color = p.ink)
            DateBox(last, "stats-to") { last = it }
            PaperButton(
                "Show",
                {
                    val a = runCatching { LocalDate.parse(first.trim()) }.getOrNull()
                    val b = runCatching { LocalDate.parse(last.trim()) }.getOrNull()
                    wrong = a == null || b == null || a.isAfter(b) || b.isAfter(today)
                    if (!wrong) use(a!! to b!!)
                },
                Modifier.testTag("stats-show"),
                small = true,
            )
        }
        if (wrong) Text("Write dates as ${today}, the first no later than the last, and none after today.", fontSize = 12.sp, color = p.bad, modifier = Modifier.testTag("stats-wrong"))
        Text("At most a year is shown.", fontSize = 11.sp, color = p.ink2)
    }
}

@Composable
private fun DateBox(value: String, tag: String, onChange: (String) -> Unit) {
    val p = LocalPaper.current
    Box(Modifier.width(120.dp).background(p.bg, Wobble.Small).border(1.5.dp, p.pen, Wobble.Small).padding(horizontal = 10.dp, vertical = 8.dp)) {
        BasicTextField(value, onChange, singleLine = true, textStyle = TextStyle(color = p.ink, fontSize = 14.sp), cursorBrush = SolidColor(p.ink), modifier = Modifier.testTag(tag))
    }
}
