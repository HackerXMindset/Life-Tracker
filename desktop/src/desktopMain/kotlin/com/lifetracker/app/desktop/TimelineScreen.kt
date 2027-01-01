package com.lifetracker.app.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.data.DayPieMath
import com.lifetracker.app.plan.DayPlan
import com.lifetracker.app.timeline.Categories
import com.lifetracker.app.timeline.Category
import com.lifetracker.app.timeline.CategoryRules
import com.lifetracker.app.timeline.DayEdit
import com.lifetracker.app.timeline.DayEdits
import com.lifetracker.app.timeline.DayModel
import com.lifetracker.app.timeline.DayView
import com.lifetracker.app.timeline.Segment
import com.lifetracker.app.timeline.Total
import com.lifetracker.app.timeline.categoryTotals
import com.lifetracker.app.tracking.Block
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.Wobble
import java.time.LocalDate
import java.time.ZoneId

/** Colours for the day's names, given out in order of time so the big ones never share one. */
private val SLICE_COLORS = listOf(
    0xFF2E6FD8, 0xFF2E9E5B, 0xFFE08A00, 0xFFD64545, 0xFF8E5BD6, 0xFF1AA7A7,
    0xFFC2569B, 0xFF7A6A4F, 0xFF5B7F2B, 0xFF3D5A80, 0xFFB5651D, 0xFF6D6875,
).map { Color(it) }

/** Blocks shorter than this stay in the strip and the totals but are left out of the "In order" list. */
private const val LIST_FROM_MS = 60_000L

private class Loaded(val date: LocalDate, val segments: List<Segment>, val error: String?)

/**
 * The Timeline page: a day as a strip and a pie, what took the time, and the blocks in order.
 *
 * It reads again when the day changes, when the program or site in front changes, and once a minute while a block goes on.
 * The person's changes ([edits]) are laid over what was read; the record underneath stays as it was.
 */
@Composable
fun TimelinePage(
    loadDay: suspend (LocalDate, Block?) -> List<Segment>,
    now: Block?,
    currentSite: String?,
    modifier: Modifier = Modifier,
    today: () -> LocalDate = LocalDate::now,
    zone: ZoneId = ZoneId.systemDefault(),
    rules: CategoryRules = CategoryRules(),
    onCategory: (String, String) -> Unit = { _, _ -> },
    edits: List<DayEdit> = emptyList(),
    onEdit: (DayEdit) -> Unit = {},
    onUndo: (Long) -> Unit = {},
    plan: DayPlan? = LocalDayPlan.current,
    shownDay: MutableState<LocalDate?> = remember { mutableStateOf<LocalDate?>(null) },
) {
    val p = LocalPaper.current
    // Null follows "today", so a window left open over midnight moves on by itself.
    var picked by shownDay
    val history = LocalPageHistory.current
    val todayDate = today()
    val date = picked ?: todayDate
    fun go(to: LocalDate) { picked = to.takeIf { it != todayDate } }

    var loaded by remember { mutableStateOf<Loaded?>(null) }
    LaunchedEffect(date, now?.startMs, now?.process, (now?.durationMs ?: 0) / 60_000, currentSite) {
        loaded = try {
            Loaded(date, loadDay(date, now), null)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Loaded(date, emptyList(), e.message ?: e.javaClass.simpleName)
        }
    }

    var chosen by remember(date) { mutableStateOf<String?>(null) }
    var tapped by remember(date) { mutableStateOf<Long?>(null) }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        DayPicker(date, todayDate, ::go)
        PhoneDayCard(date, zone)

        val day = loaded?.takeIf { it.date == date }
        if (day == null) return@Column
        day.error?.let { Text("Could not read this day: $it", fontSize = 13.sp, color = p.bad) }
        val segments = DayEdits.apply(day.segments, edits)
        val changes = DayEdits.onDay(edits, DayView.dayRange(date, zone))
        if (segments.isEmpty()) {
            PaperCard(Modifier.fillMaxWidth(), shadow = false) {
                val words = if (day.segments.isEmpty()) "Nothing was recorded on this day." else "Everything on this day is hidden."
                Text(words, fontSize = 13.sp, color = p.ink2, modifier = Modifier.testTag("day-empty"))
            }
            if (changes.isNotEmpty()) ChangesCard(changes, zone, onUndo)
            history?.let { PageHistoryCard(date, zone, changes, it) }
            plan?.let { DayPlanSection(it, date, todayDate) }
            return@Column
        }

        val slices = DayPieMath.slices(segments.map { DayPieMath.Piece(it.name, 0, it.startMs, it.endMs) })
        val total = DayPieMath.totalMs(slices)
        val colors = slices.mapIndexed { i, s -> s.label to SLICE_COLORS[i % SLICE_COLORS.size] }.toMap()

        PaperCard(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Stat("On the computer", TrackingText.duration(total), "stat-total")
                Stat("First seen", DayModel.clock(segments.first().startMs, zone), "stat-first")
                Stat("Last seen", DayModel.clock(segments.last().endMs, zone), "stat-last")
            }
            Spacer(Modifier.height(14.dp))
            DayStrip(segments, DayView.dayRange(date, zone), colors, chosen) { ms -> tapped = ms }
            val at = tapped?.let { DayModel.segmentAt(segments, it) }
            Spacer(Modifier.height(8.dp))
            Text(
                if (at == null) "Click the strip to see what was in front then." else describe(at, zone),
                fontSize = 12.sp, color = p.ink2, modifier = Modifier.testTag("strip-readout"),
            )
        }

        PaperCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Pie(slices, colors, chosen)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    slices.take(8).forEach { s ->
                        TotalRow(s.label, s.ms, total, colors[s.label] ?: p.ink2, chosen == s.label, "slice-${s.label}") {
                            chosen = if (chosen == s.label) null else s.label
                        }
                    }
                    if (slices.size > 8) Text("and ${slices.size - 8} more below", fontSize = 12.sp, color = p.ink2)
                }
            }
        }

        CategoriesCard(categoryTotals(segments, rules), total)

        // A browser's row only labels its time without a known website; the websites have their own labels.
        TotalsCard("Programs", DayView.programTotals(segments), total, "program", rules, CategoryRules::appKey, onCategory) {
            if (DayView.isBrowser(it)) "Other pages: " else ""
        }
        val sites = DayView.siteTotals(segments)
        if (sites.isNotEmpty()) {
            TotalsCard("Websites", sites, total, "site", rules, CategoryRules::siteKey, onCategory) { "" }
        } else {
            history?.let { PageHistoryCard(date, zone, changes, it) }
        }

        InOrder(segments, zone, rules, onEdit)
        if (changes.isNotEmpty()) ChangesCard(changes, zone, onUndo)
        plan?.let { DayPlanSection(it, date, todayDate) }
    }
}

@Composable
private fun DayPicker(date: LocalDate, today: LocalDate, go: (LocalDate) -> Unit) {
    val p = LocalPaper.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column {
            Text(DayModel.title(date, today), fontWeight = FontWeight.Bold, fontSize = 20.sp, color = p.ink, modifier = Modifier.testTag("day-title"))
            Text(DayModel.subtitle(date), fontSize = 13.sp, color = p.ink2, modifier = Modifier.testTag("day-subtitle"))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Move("‹ Month", "month-prev") { go(DayModel.move(date, today, months = -1)) }
            Move("‹ Week", "week-prev") { go(DayModel.move(date, today, days = -7)) }
            Move("‹ Day", "day-prev") { go(DayModel.move(date, today, days = -1)) }
            Move("Day ›", "day-next", date != today) { go(DayModel.move(date, today, days = 1)) }
            Move("Week ›", "week-next", date != today) { go(DayModel.move(date, today, days = 7)) }
            Move("Month ›", "month-next", date != today) { go(DayModel.move(date, today, months = 1)) }
            Move("Today", "day-today", date != today) { go(today) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DayModel.weekOf(date).forEach { d ->
                val on = d == date
                val future = d.isAfter(today)
                Box(
                    Modifier
                        .weight(1f)
                        .background(if (on) p.ink else p.surface, Wobble.Small)
                        .border(1.dp, p.line, Wobble.Small)
                        .clickable(enabled = !future) { go(d) }
                        .padding(vertical = 8.dp)
                        .testTag("day-$d"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "${d.dayOfWeek.name.take(1)}${d.dayOfWeek.name.substring(1, 3).lowercase()} ${d.dayOfMonth}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (on) p.bg else if (future) p.line else p.ink,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun Move(label: String, tag: String, enabled: Boolean = true, onClick: () -> Unit) {
    PaperButton(label, onClick, Modifier.testTag(tag), style = PaperButtonStyle.Ghost, small = true, enabled = enabled)
}

@Composable
private fun Stat(label: String, value: String, tag: String) {
    val p = LocalPaper.current
    Column {
        Text(label, fontSize = 12.sp, color = p.ink2)
        Text(value, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = p.ink, modifier = Modifier.testTag(tag))
    }
}

/** The 24 hours as one bar, midnight to midnight. */
@Composable
private fun DayStrip(segments: List<Segment>, day: LongRange, colors: Map<String, Color>, chosen: String?, onTap: (Long) -> Unit) {
    val p = LocalPaper.current
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .testTag("day-strip")
            .pointerInput(day) {
                detectTapGestures { at -> onTap(day.first + ((at.x / size.width.toFloat()) * (day.last - day.first + 1)).toLong()) }
            },
    ) {
        drawRect(p.surface2)
        segments.forEach { s ->
            val x = DayModel.fraction(s.startMs, day) * size.width
            val w = (DayModel.fraction(s.endMs, day) * size.width - x).coerceAtLeast(1f)
            val color = colors[s.name] ?: p.ink2
            drawRect(if (chosen == null || chosen == s.name) color else color.copy(alpha = 0.22f), Offset(x, 0f), Size(w, size.height))
        }
        // A faint mark every six hours.
        for (i in 1..3) drawLine(p.pen.copy(alpha = 0.35f), Offset(size.width * i / 4f, 0f), Offset(size.width * i / 4f, size.height))
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf("00", "06", "12", "18", "24").forEach { Text(it, fontSize = 11.sp, color = p.ink2) }
    }
}

@Composable
private fun Pie(slices: List<DayPieMath.Slice>, colors: Map<String, Color>, chosen: String?) {
    val p = LocalPaper.current
    Canvas(Modifier.size(200.dp).testTag("day-pie")) {
        DayPieMath.sweeps(slices).forEachIndexed { i, (start, sweep) ->
            val name = slices[i].label
            val color = colors[name] ?: p.ink2
            drawArc(if (chosen == null || chosen == name) color else color.copy(alpha = 0.22f), start - 90f, sweep, true)
            drawArc(p.surface, start - 90f, sweep, true, style = Stroke(2f))
        }
    }
}

@Composable
internal fun TotalRow(name: String, ms: Long, total: Long, color: Color?, on: Boolean, tag: String, onClick: (() -> Unit)? = null) {
    val p = LocalPaper.current
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (color != null) {
            Box(Modifier.size(10.dp).background(color))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            name, fontSize = 13.sp, color = p.ink, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        Text("${TrackingText.duration(ms)} · ${DayPieMath.percent(ms, total)}%", fontSize = 12.sp, color = p.ink2)
    }
}

@Composable
internal fun CategoriesCard(totals: List<Pair<Category, Long>>, dayTotal: Long) {
    val p = LocalPaper.current
    PaperCard(Modifier.fillMaxWidth()) {
        Text("Categories", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        Spacer(Modifier.height(8.dp))
        // One bar split by category, then the same as a list.
        Row(Modifier.fillMaxWidth().height(14.dp).background(p.surface2)) {
            totals.filter { it.second > 0 }.forEach { (c, ms) -> Box(Modifier.weight(ms.toFloat()).height(14.dp).background(Color(c.argb))) }
        }
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            totals.forEach { (c, ms) -> TotalRow(c.name, ms, dayTotal, Color(c.argb), false, "category-${c.name}") }
        }
    }
}

/** A list of names with their time; each has its category as a button that opens the choices under it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TotalsCard(
    title: String,
    totals: List<Total>,
    dayTotal: Long,
    tag: String,
    rules: CategoryRules,
    keyOf: (String) -> String,
    onCategory: (String, String) -> Unit,
    before: (String) -> String,
) {
    val p = LocalPaper.current
    var open by remember { mutableStateOf<String?>(null) }
    PaperCard(Modifier.fillMaxWidth()) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            totals.take(15).forEach { t ->
                val key = keyOf(t.name)
                val category = rules.ofKey(key)
                Column {
                    TotalRow(t.name, t.ms, dayTotal, Color(category.argb), false, "$tag-${t.name}")
                    Text(
                        before(t.name) + category.name + "  (change)",
                        fontSize = 11.sp,
                        color = p.ink2,
                        modifier = Modifier.padding(start = 18.dp).clickable { open = if (open == key) null else key }.testTag("change-$tag-${t.name}"),
                    )
                    if (open == key) {
                        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            (Categories.ALL + Categories.NOT_SORTED).forEach { c ->
                                PaperButton(
                                    c.name,
                                    onClick = { onCategory(key, c.id); open = null },
                                    modifier = Modifier.testTag("pick-${c.name}"),
                                    style = if (c == category) PaperButtonStyle.Dark else PaperButtonStyle.Ghost,
                                    small = true,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (totals.size > 15) Text("and ${totals.size - 15} more", fontSize = 12.sp, color = p.ink2)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InOrder(segments: List<Segment>, zone: ZoneId, rules: CategoryRules, onEdit: (DayEdit) -> Unit) {
    val p = LocalPaper.current
    val long = segments.filter { it.durationMs >= LIST_FROM_MS }
    var open by remember { mutableStateOf<Long?>(null) }
    PaperCard(Modifier.fillMaxWidth()) {
        Text("In order", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        Text("Click a row to change it.", fontSize = 12.sp, color = p.ink2)
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            long.forEach { s ->
                Column(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().clickable { open = if (open == s.startMs) null else s.startMs }.testTag("row-${s.startMs}")) {
                        Text(describe(s, zone), fontSize = 13.sp, color = p.ink)
                        s.title?.let { Text(it, fontSize = 11.sp, color = p.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        if (s.categoryId != null) Text("Set to ${rules.of(s).name} for this time", fontSize = 11.sp, color = p.ink2)
                    }
                    if (open == s.startMs) {
                        fun done(edit: DayEdit) {
                            onEdit(edit)
                            open = null
                        }
                        val next = DayEdits.joinable(long, s)
                        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            (Categories.ALL + Categories.NOT_SORTED).forEach { c ->
                                PaperButton(
                                    c.name,
                                    onClick = { done(DayEdit(kind = DayEdit.Kind.Category, startMs = s.startMs, endMs = s.endMs, categoryId = c.id)) },
                                    modifier = Modifier.testTag("row-pick-${c.name}"),
                                    style = if (c == rules.of(s)) PaperButtonStyle.Dark else PaperButtonStyle.Ghost,
                                    small = true,
                                )
                            }
                            PaperButton(
                                "Hide",
                                onClick = { done(DayEdit(kind = DayEdit.Kind.Hide, startMs = s.startMs, endMs = s.endMs)) },
                                modifier = Modifier.testTag("row-hide"),
                                style = PaperButtonStyle.Danger,
                                small = true,
                            )
                            if (next != null) {
                                PaperButton(
                                    "Join up to the ${DayModel.clock(next.startMs, zone)} one",
                                    onClick = {
                                        done(DayEdit(kind = DayEdit.Kind.Join, startMs = s.startMs, endMs = next.endMs, process = s.process, site = s.site))
                                    },
                                    modifier = Modifier.testTag("row-join"),
                                    style = PaperButtonStyle.Ghost,
                                    small = true,
                                )
                            }
                        }
                    }
                }
            }
        }
        val short = segments.size - long.size
        if (short > 0) Text("$short shorter than a minute are not listed.", fontSize = 12.sp, color = p.ink2)
    }
}

/** What the person changed on this day, each with a way back. */
@Composable
private fun ChangesCard(changes: List<DayEdit>, zone: ZoneId, onUndo: (Long) -> Unit) {
    val p = LocalPaper.current
    PaperCard(Modifier.fillMaxWidth()) {
        Text("Your changes", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        Text("The record itself is kept. Undo brings it back.", fontSize = 12.sp, color = p.ink2)
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            changes.forEach { e ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(changeLine(e, zone), fontSize = 13.sp, color = p.ink, modifier = Modifier.weight(1f).testTag("change-${e.id}"))
                    PaperButton("Undo", onClick = { onUndo(e.id) }, style = PaperButtonStyle.Ghost, small = true, modifier = Modifier.testTag("undo-${e.id}"))
                }
            }
        }
    }
}

private fun changeLine(e: DayEdit, zone: ZoneId): String {
    val what = when (e.kind) {
        DayEdit.Kind.Hide -> "hidden"
        DayEdit.Kind.Category -> "set to ${Categories.byId(e.categoryId).name}"
        DayEdit.Kind.Join -> "joined as ${e.name}"
    }
    return "${DayModel.clock(e.startMs, zone)} to ${DayModel.clock(e.endMs, zone)}: $what"
}

private fun describe(s: Segment, zone: ZoneId): String =
    "${DayModel.clock(s.startMs, zone)} to ${DayModel.clock(s.endMs, zone)}  ${s.name} (${TrackingText.duration(s.durationMs)})"
