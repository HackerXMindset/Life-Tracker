package com.lifetracker.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.R
import com.lifetracker.app.data.PhoneSessionLines
import com.lifetracker.app.data.ActivityTypeEntity
import com.lifetracker.app.data.CallEntity
import com.lifetracker.app.data.ChargeOverlap
import com.lifetracker.app.data.CallStats
import com.lifetracker.app.data.ChargeSessionEntity
import com.lifetracker.app.data.ChargeStats
import com.lifetracker.app.data.DayLayout
import com.lifetracker.app.data.EntryEntity
import com.lifetracker.app.data.MealEntity
import com.lifetracker.app.data.NoteEntity
import com.lifetracker.app.data.PlaceRules
import com.lifetracker.app.data.SleepNightEntity
import com.lifetracker.app.data.SleepStats
import com.lifetracker.app.data.TimeWarp
import com.lifetracker.app.data.TimelineEditEntity
import com.lifetracker.app.data.TimelineEdits
import com.lifetracker.app.data.TodoEntity
import com.lifetracker.app.data.TripEntity
import com.lifetracker.app.data.InsideWalk
import com.lifetracker.app.data.TripModes
import com.lifetracker.app.data.TripRules
import com.lifetracker.app.data.UsageDays
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperDialog
import com.lifetracker.app.ui.theme.PaperPill
import com.lifetracker.app.ui.theme.Wobble
import com.lifetracker.app.ui.theme.pencilShadow
import java.time.Instant
import java.time.ZoneId

/** What tapping each kind of thing on the Timeline does, and what the cards need to know to draw themselves. */
class DayActions(
    val types: List<ActivityTypeEntity>,
    val projectNames: Map<String, String>,
    val habitNames: Map<String, String>,
    val onEntry: (EntryEntity) -> Unit,
    val onApp: (UsageDays.Block) -> Unit,
    val onTodo: (TodoEntity) -> Unit,
    val onPlaces: () -> Unit,
    val onCalls: () -> Unit,
    val onCharging: () -> Unit,
    val onSleep: () -> Unit,
    /** Tapping a workout from the band opens it in Health data (with its route). */
    val onWorkout: (String) -> Unit = {},
    val onFood: () -> Unit,
    val onFillIn: (startMs: Long, endMs: Long) -> Unit,
    val onTripMode: (TripEntity, String) -> Unit,
    /** Tapping a trip shows just that trip on a map in a card. */
    val onShowTrip: (TripEntity) -> Unit,
    val onUnknownJourney: (DayLayout.Travel, String) -> Unit,
    /** What you changed about things on the Timeline, by [TimelineEdits.key]. */
    val edits: Map<String, TimelineEditEntity>,
    val onEditItem: (DayLayout.Item) -> Unit,
    val onEditPlace: (DayLayout.Place) -> Unit,
    val onEditTrip: (TripEntity) -> Unit,
    /** You dragged the stay (first) onto the stay next to it (second): they are to be joined. Null when joining is off. */
    val onJoinStays: ((DayLayout.Place, DayLayout.Place) -> Unit)? = null,
    /** You dragged a phone period (first) onto the one next to it (second): they are to be joined. Null when joining is off. */
    val onJoinPhone: ((DayLayout.Item, DayLayout.Item) -> Unit)? = null,
    /** Whether to show the quick buttons that ask how you travelled (Timeline settings). */
    val askHowTravelled: Boolean = true,
    /** The icon you gave an app, by its package name (apps without one are left out). */
    val appIcons: Map<String, String> = emptyMap(),
    /** When the phone was on charge (start, end), to show the small bolt on rows that overlap it. */
    val chargeSpans: List<Pair<Long, Long>> = emptyList(),
    /** Each place's category look (colour, icon, name) by place id. */
    val placeLooks: Map<String, com.lifetracker.app.data.PlaceLook> = emptyMap(),
)

private val PLACE_COLORS = listOf(
    Color(0xFF8E94E8), Color(0xFF4FB38A), Color(0xFFE0A84A), Color(0xFFE08A5F), Color(0xFFD27BA8), Color(0xFF62A9D6),
)

/** The colour a place gets when you have not given its stay a category: the same name always gets the same colour. */
internal fun placeColorOf(name: String): Color = PLACE_COLORS[Math.floorMod(name.hashCode(), PLACE_COLORS.size)]

private fun clock(ms: Long): String =
    Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).let { formatMinute(it.hour * 60 + it.minute) }

private fun lengthText(ms: Long): String = formatDuration(((ms + 30_000L) / 60_000L).toInt().coerceAtLeast(1))

/** "10:21–10:51 pm" (the am or pm once when both are the same), or "10:21 pm to now" for something still going. */
private fun range(startMs: Long, endMs: Long?): String {
    val s = clock(startMs)
    if (endMs == null) return "$s to now"
    val e = clock(endMs)
    return (if (s.takeLast(2) == e.takeLast(2)) s.dropLast(3) else s) + "–" + e
}

private enum class Bar { PLACE, LINE, LINE_UNKNOWN, THING, MOMENT, GAP, QUIET }

private fun gapBar(g: DayLayout.Gap) = if (g.kind == DayLayout.GapKind.NO_DATA) Bar.GAP else Bar.QUIET

/** One thing on the calendar: where its line goes, and the card that sits beside it. */
private class Slot(
    val key: String,
    val startMs: Long,
    val endMs: Long,
    val bar: Bar,
    val color: Color,
    /** A place's name, written sideways on its thick bar. */
    val label: String? = null,
    val card: @Composable () -> Unit,
) {
    var lane: Int = 0
}

/** The box round a stay at a place: the stay's own row and the things that happened during it. */
private class Frame(val first: Slot, val members: List<Slot>)

private val RULER_WIDTH = 0.dp
private val LANE_WIDTH = 13.dp
private val BAR_WIDTH = 9.dp

/** The first lane holds places and journeys: a thick rounded bar for a stay, with its name written down it. */
private val PLACE_LANE = 26.dp
private val PLACE_BAR = 20.dp
private val FRAME_PAD = 5.dp

/** The space between two rows, and the smallest a row is: a thing, place or journey, and an Offline / No data line. */
private const val PHONE_DRAG = "ph|"
private val ROW_GAP = 6.dp
private val ROW_MIN = 44.dp
private val GAP_MIN = 26.dp
/** Where the page put things this time: the one map the lines and rows use (see TimeWarp). */
private class WarpHolder {
    var warp: TimeWarp.Warp? = null
    var tops: List<Float> = emptyList()
    var heights: List<Int> = emptyList()
    var cardX: Float = 0f
    var cardWidth: Float = 0f
}

/** What is going on while a stay is being dragged onto its neighbour (see [DayCalendar]). */
private class StayDrag {
    val coordinates = HashMap<String, androidx.compose.ui.layout.LayoutCoordinates>()
    var key by mutableStateOf<String?>(null)
    var dy by mutableFloatStateOf(0f)
    var startY = 0f

    /** The neighbour the dragged stay is over right now. */
    var over by mutableStateOf<String?>(null)

    fun reset() {
        key = null
        dy = 0f
        over = null
    }

    fun windowTop(k: String): Float? = coordinates[k]?.takeIf { it.isAttached }?.boundsInWindow()?.top
    fun contains(k: String, y: Float): Boolean =
        coordinates[k]?.takeIf { it.isAttached }?.boundsInWindow()?.let { y >= it.top && y <= it.bottom } == true
}

/**
 * The whole day as one list. Every place, journey, phone period, call and so on has a thick line and one small row beside it.
 * There is no hour ruler: rows stack one under the other, and a line runs from its own row down to the row where it ended.
 * Tap a row to open it in place, long-press to edit.
 */
@Composable
fun DayCalendar(rows: List<DayLayout.Row>, a: DayActions, collapsed: Boolean = false) {
    val paper = LocalPaper.current
    val fixed = ArrayList<Slot>()
    val packed = ArrayList<Slot>()
    val frames = ArrayList<Frame>()
    val stayDrag = remember { StayDrag() }
    val placeByKey = rows.filterIsInstance<DayLayout.Place>().associateBy { it.key }
    // Every phone period of the day in order: a period can be dragged onto the one before or after it.
    val phoneItems = rows.flatMap { r ->
        when (r) {
            is DayLayout.Place -> r.children.filterIsInstance<DayLayout.Thing>().map { it.item }
            is DayLayout.Thing -> listOf(r.item)
            else -> emptyList()
        }
    }.filter { it.kind == DayLayout.Kind.PHONE }.sortedBy { it.startMs }

    @Composable
    fun thingSlot(item: DayLayout.Item): Slot {
        val look = describe(item, a)
        val moment = !item.showEnd || item.endMs <= item.startMs
        // The charging rows themselves do not need the bolt.
        val chargedMs = if (item.kind == DayLayout.Kind.CHARGE || !ChargeOverlap.during(item.startMs, item.endMs, a.chargeSpans)) 0L
        else ChargeOverlap.overlapMs(item.startMs, item.endMs, a.chargeSpans)
        return Slot(
            key = "i|" + item.key,
            startMs = item.startMs,
            endMs = if (moment) item.coveredEndMs else item.endMs,
            bar = if (moment) Bar.MOMENT else Bar.THING,
            color = look.color,
            card = {
                val at = phoneItems.indexOfFirst { it.key == item.key }
                val near = if (item.kind != DayLayout.Kind.PHONE || a.onJoinPhone == null || at < 0) emptyList()
                else listOfNotNull(phoneItems.getOrNull(at - 1), phoneItems.getOrNull(at + 1)).map { PHONE_DRAG + it.key }
                ThingCard(
                    item, look, chargedMs, stayDrag, near,
                    onJoin = { other -> phoneItems.firstOrNull { PHONE_DRAG + it.key == other }?.let { a.onJoinPhone?.invoke(item, it) } },
                )
            },
        )
    }

    for (row in rows) {
        when (row) {
            is DayLayout.Place -> {
                val chosen = TimelineEdits.category(a.edits[TimelineEdits.key(TimelineEdits.VISIT, row.visit.id)])?.let { a.types.byId(it) }
                val placeCharged = ChargeOverlap.overlapMs(row.startMs, row.endMs, a.chargeSpans).takeIf { ChargeOverlap.during(row.startMs, row.endMs, a.chargeSpans) } ?: 0L
                val look = a.placeLooks[row.placeId]
                val placeSlot = Slot(
                    "p|" + row.key, row.startMs, row.endMs, Bar.PLACE,
                    chosen?.displayColor() ?: look?.let { argbColor(it.color) } ?: placeColorOf(row.name),
                    label = row.name,
                    card = {
                        val near = if (a.onJoinStays == null) emptyList() else DayLayout.stayNeighbours(rows, row.key).toList().filterNotNull().map { it.key }
                        PlaceCard(
                            row, chosen, a, placeCharged, look, stayDrag, near,
                            onJoin = { other -> placeByKey[other]?.let { a.onJoinStays?.invoke(row, it) } },
                        )
                    },
                )
                fixed += placeSlot
                val inside = ArrayList<Slot>()
                // Collapsed: the stay is only its heading, without the apps and entries inside it.
                for (child in if (collapsed) emptyList() else row.children) {
                    when (child) {
                        is DayLayout.Thing -> inside += thingSlot(child.item)
                        is DayLayout.Gap -> inside += Slot("g|" + child.key, child.startMs, child.endMs, gapBar(child), paper.ink2) { GapCard(child, a) }
                        else -> Unit
                    }
                }
                packed += inside
                frames += Frame(placeSlot, inside)
            }
            is DayLayout.Travel -> {
                val trip = row.trip
                val unknown = TripModes.styledUnknown(trip)
                fixed += Slot("t|" + row.key, row.startMs, row.endMs, if (unknown) Bar.LINE_UNKNOWN else Bar.LINE, if (unknown) paper.sun else paper.ink2) { TravelCard(row, a) }
            }
            is DayLayout.Thing -> packed += thingSlot(row.item)
            is DayLayout.Gap -> fixed += Slot("g|" + row.key, row.startMs, row.endMs, gapBar(row), paper.ink2) { GapCard(row, a) }
        }
    }
    if (fixed.isEmpty() && packed.isEmpty()) return

    val packedLanes = DayLayout.lanes(packed.map { it.startMs to maxOf(it.endMs, it.startMs + 60_000L) })
    packed.forEachIndexed { i, s -> s.lane = packedLanes[i] + 1 }
    val slots = (fixed + packed).sortedBy { it.startMs }
    val laneCount = (slots.maxOf { it.lane } + 1).coerceAtLeast(1)
    val to = slots.maxOf { it.endMs }
    val hatch = paper.ink2.copy(alpha = 0.22f)
    val quietBar = paper.ink2.copy(alpha = 0.32f)
    val holder = remember { WarpHolder() }
    val measurer = rememberTextMeasurer()
    val labelStyle = LocalTextStyle.current.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
    val frameFill = paper.surface.copy(alpha = 0.35f)
    val frameLine = paper.line
    val frameRanges = frames.map { f ->
        val i = slots.indexOf(f.first)
        i to maxOf(i, f.members.maxOfOrNull { slots.indexOf(it) } ?: i)
    }

    // A bar that would write the same name as the bar just above it (one place split in two) stays unwritten, so names do not double.
    val unwritten = HashSet<String>()
    run {
        var prev: DayLayout.BarName? = null
        for (s in slots) {
            if (s.bar != Bar.PLACE) {
                if (s.lane == 0) prev = null
                continue
            }
            val here = DayLayout.BarName(s.label.orEmpty(), s.startMs, s.endMs)
            if (DayLayout.repeatsName(prev, here)) unwritten += s.key
            prev = here
        }
    }
    androidx.compose.ui.layout.Layout(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val warp = holder.warp ?: return@drawBehind
                val railLeft = RULER_WIDTH.toPx()
                val laneW = LANE_WIDTH.toPx()
                val barW = BAR_WIDTH.toPx()
                val placeLane = PLACE_LANE.toPx()
                val placeBar = PLACE_BAR.toPx()
                // The boxes round each stay and what happened in it, behind everything else.
                val tops = holder.tops
                val heights = holder.heights
                if (tops.size == slots.size && heights.size == slots.size) {
                    val pad = FRAME_PAD.toPx()
                    val grow = 3.dp.toPx()
                    frameRanges.forEach { (i, j) ->
                        if (i < 0) return@forEach
                        val y0 = tops[i] - grow
                        val y1 = tops[j] + heights[j] + grow
                        val tl = Offset(holder.cardX - pad, y0)
                        val sz = androidx.compose.ui.geometry.Size(holder.cardWidth + pad * 2, y1 - y0)
                        drawRoundRect(frameFill, tl, sz, CornerRadius(12.dp.toPx()))
                        drawRoundRect(frameLine, tl, sz, CornerRadius(12.dp.toPx()), style = Stroke(1.25.dp.toPx()))
                    }
                }
                for (s in slots) {
                    // Lane 0 is the wide one for places; the others are narrow.
                    val laneLeft = if (s.lane == 0) railLeft else railLeft + placeLane + (s.lane - 1) * laneW
                    val laneSpan = if (s.lane == 0) placeLane else laneW
                    val centre = laneLeft + laneSpan / 2
                    val x = centre - barW / 2
                    val top = warp.y(s.startMs)
                    val height = warp.y(s.endMs) - top
                    when (s.bar) {
                        Bar.PLACE -> {
                            val px = centre - placeBar / 2
                            drawRoundRect(s.color, Offset(px, top), androidx.compose.ui.geometry.Size(placeBar, height), CornerRadius(placeBar / 2))
                            val name = s.label
                            if (name != null && s.key !in unwritten && height > 44.dp.toPx()) {
                                val light = s.color.red * 0.299f + s.color.green * 0.587f + s.color.blue * 0.114f > 0.6f
                                val text = measurer.measure(
                                    text = name.uppercase(),
                                    style = labelStyle.copy(color = if (light) Color(0xFF1C1C1E) else Color.White),
                                    overflow = TextOverflow.Ellipsis,
                                    softWrap = false,
                                    maxLines = 1,
                                    constraints = Constraints(maxWidth = (height - 14.dp.toPx()).toInt().coerceAtLeast(1)),
                                )
                                val cy = top + 8.dp.toPx() + text.size.width / 2f
                                rotate(90f, Offset(centre, cy)) {
                                    drawText(text, topLeft = Offset(centre - text.size.width / 2f, cy - text.size.height / 2f))
                                }
                            }
                        }
                        Bar.THING -> drawRoundRect(
                            s.color, Offset(x, top), androidx.compose.ui.geometry.Size(barW, height),
                            CornerRadius(barW / 2),
                        )
                        Bar.MOMENT -> drawCircle(s.color, 5.dp.toPx(), Offset(x + barW / 2, top))
                        Bar.LINE, Bar.LINE_UNKNOWN -> drawLine(
                            s.color, Offset(x + barW / 2, top), Offset(x + barW / 2, top + height), 4.dp.toPx(),
                        )
                        Bar.QUIET -> drawRoundRect(
                            quietBar, Offset(x, top), androidx.compose.ui.geometry.Size(barW, height),
                            CornerRadius(barW / 2),
                        )
                        Bar.GAP -> {
                            clipRect(x, top, x + barW, top + height) {
                                var k = -barW
                                while (k < height + barW) {
                                    drawLine(hatch, Offset(x, top + k + barW), Offset(x + barW, top + k), 1.dp.toPx())
                                    k += 5.dp.toPx()
                                }
                            }
                        }
                    }
                }
            },
        content = {
            slots.forEach { s ->
                key(s.key) {
                    Box(modifier = Modifier.zIndex(if (stayDrag.key != null && s.key == "p|" + stayDrag.key) 1f else 0f)) { s.card() }
                }
            }
        },
    ) { measurables, constraints ->
        val cardX = (RULER_WIDTH + PLACE_LANE + LANE_WIDTH * (laneCount - 1) + 8.dp + FRAME_PAD).roundToPx()
        val cardWidth = (constraints.maxWidth - cardX - FRAME_PAD.roundToPx()).coerceAtLeast(0)
        val cards = measurables.map {
            it.measure(androidx.compose.ui.unit.Constraints(minWidth = cardWidth, maxWidth = cardWidth))
        }
        val gapPx = ROW_GAP.toPx()
        val built = TimeWarp.compact(slots.map { it.startMs }, cards.map { it.height + gapPx }, to)
        holder.warp = built.warp
        holder.tops = built.tops
        holder.heights = cards.map { it.height }
        holder.cardX = cardX.toFloat()
        holder.cardWidth = cardWidth.toFloat()
        val bottom = built.tops.last() + cards.last().height
        layout(constraints.maxWidth, bottom.toInt()) {
            cards.forEachIndexed { i, card -> card.place(cardX, built.tops[i].toInt()) }
        }
    }
}

/** A hand-drawn outline in pen, always drawn as one continuous stroke. */
private fun Modifier.penOutline(shape: Shape, color: Color, width: Dp = 1.25.dp): Modifier = drawBehind {
    val outline = shape.createOutline(size, layoutDirection, this)
    drawOutline(outline, color, style = Stroke(width = width.toPx()))
}

@Composable
private fun PlaceCard(
    p: DayLayout.Place,
    chosen: ActivityTypeEntity?,
    a: DayActions,
    chargedMs: Long,
    look: com.lifetracker.app.data.PlaceLook?,
    drag: StayDrag,
    /** The keys of the stays next to this one, the only ones it can be dragged onto. */
    near: List<String>,
    onJoin: (String) -> Unit,
) {
    val paper = LocalPaper.current
    val shape = Wobble.Small
    val dragged = drag.key == p.key
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { drag.coordinates[p.key] = it }
            .graphicsLayer { translationY = if (dragged) drag.dy else 0f }
            // The box round the stay is drawn by the calendar, so this row is only its heading.
            .clip(shape)
            .background(if (dragged) paper.surface.copy(alpha = 0.9f) else if (drag.over == p.key) paper.sun.copy(alpha = 0.35f) else Color.Transparent)
            .clickable { a.onEditPlace(p) }
            .pointerInput(p.key, near) {
                if (near.isEmpty()) return@pointerInput
                detectDragGesturesAfterLongPress(
                    onDragStart = { offset ->
                        drag.key = p.key
                        drag.dy = 0f
                        drag.over = null
                        drag.startY = (drag.windowTop(p.key) ?: 0f) + offset.y
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        drag.dy += amount.y
                        val y = drag.startY + drag.dy
                        drag.over = near.firstOrNull { drag.contains(it, y) }
                    },
                    onDragEnd = {
                        val target = drag.over
                        drag.reset()
                        if (target != null) onJoin(target)
                    },
                    onDragCancel = { drag.reset() },
                )
            }
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = ROW_MIN - 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (look != null && look.icon.isNotEmpty()) IconGlyph(icon = look.icon, tint = chosen?.displayColor() ?: argbColor(look.color), size = 20.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(text = p.name, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, color = paper.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = range(p.startMs, if (p.ongoing) null else p.endMs) +
                        (if (chosen != null) " · " + chosen.name else if (look != null && p.named) " · " + look.category else "") +
                        (if (!p.named) " · tap to name it" else ""),
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    color = paper.ink2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (chargedMs > 0L) ChargeBolt()
            Text(
                text = PlaceRules.durationText(p.endMs - p.startMs),
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Bold,
                color = paper.ink,
                maxLines = 1,
            )
        }
        InsideWalk.text(p.walkedMs)?.let {
            Text(text = it, fontSize = 11.sp, lineHeight = 14.sp, color = paper.ink2, maxLines = 1)
        }
        if (p.ongoing) NowRow()
    }
}

/** A continuous orange line with the time, at the bottom of a stay that is still going. */
@Composable
private fun NowRow() {
    val paper = LocalPaper.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = clock(System.currentTimeMillis()) + " now", fontSize = 11.sp, color = paper.ink2)
        Canvas(modifier = Modifier.weight(1f).height(4.dp)) {
            drawLine(
                color = paper.sun,
                start = Offset(0f, size.height / 2),
                end = Offset(size.width, size.height / 2),
                strokeWidth = 2.5.dp.toPx(),
            )
        }
    }
}

/** What a card shows for one kind of thing. */
private class Look(
    val color: Color,
    val title: String,
    val lines: List<String>,
    val chip: String?,
    val trailing: String?,
    val editable: Boolean,
    val struck: Boolean = false,
    /** True when [chip] only tells you to set a category, so it is not part of the one-line summary. */
    val hint: Boolean = false,
    /** A picture name or emoji drawn before the title; empty for none. */
    val icon: String = "",
    /** A short line of what is inside (a phone stretch: "Instagram 16m, Brave 4m"), shown on the row after the time. */
    val summary: String? = null,
    val onClick: (() -> Unit)?,
)

@Composable
private fun describe(item: DayLayout.Item, a: DayActions): Look {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val edit = { id: String, kind: String -> a.edits[TimelineEdits.key(kind, id)] }
    val chosen = { id: String, kind: String -> TimelineEdits.category(edit(id, kind))?.let { a.types.byId(it) } }
    val minutes = ((item.endMs - item.startMs) / 60_000L).toInt()
    return when (item.kind) {
        DayLayout.Kind.ENTRY -> {
            val e = item.ref as EntryEntity
            val type = a.types.byId(e.category)
            Look(
                color = type.displayColor(), title = e.title,
                lines = listOfNotNull(e.note.trim().ifEmpty { null }),
                icon = type.icon,
                chip = type.name,
                trailing = if (e.endMinute != null) formatDuration(minutes.coerceAtLeast(1)) else "moment",
                editable = true, onClick = { a.onEntry(e) },
            )
        }
        DayLayout.Kind.PHONE -> {
            val b = item.ref as UsageDays.Block
            val type = b.activityId.takeIf { it.isNotEmpty() }?.let { a.types.byId(it) }
            Look(
                color = type?.displayColor() ?: quiet, title = if (b.apps.size > 1) "Phone" else b.label,
                summary = if (b.apps.size > 1) appSummary(b.apps) else null,
                lines = PhoneSessionLines.lines(b, ZoneId.systemDefault(), withNames = b.apps.size > 1),
                icon = (if (b.apps.size <= 1) a.appIcons[b.pkg] else null).orEmpty().ifEmpty { type?.icon.orEmpty() }.ifEmpty { "smartphone" },
                chip = type?.name ?: "no category yet",
                hint = type == null,
                trailing = formatDuration(((b.activeMs + 30_000L) / 60_000L).toInt().coerceAtLeast(1)),
                editable = true, onClick = { a.onEditItem(item) },
            )
        }
        DayLayout.Kind.MEAL -> {
            val m = item.ref as MealEntity
            val over = chosen(m.id, TimelineEdits.MEAL)
            Look(
                color = (over ?: a.types.byId("Food")).displayColor(), title = m.name,
                lines = listOf(mealTypeLabel(m.mealType) + " · " + Math.round(m.kcal) + " kcal · " + Math.round(m.grams) + " g"),
                icon = (over ?: a.types.byId("Food")).icon.ifEmpty { "utensils" },
                chip = over?.name ?: "Food", trailing = null, editable = true, onClick = { a.onEditItem(item) },
            )
        }
        DayLayout.Kind.CALL -> {
            val c = item.ref as CallEntity
            val over = chosen(c.id, TimelineEdits.CALL)
            Look(
                color = over?.displayColor() ?: MaterialTheme.colorScheme.primary, title = CallStats.title(c),
                lines = listOf("Call · " + CallStats.detail(c)),
                icon = over?.icon.orEmpty().ifEmpty { "phoneCall" },
                chip = over?.name ?: "Calls and people",
                trailing = if (c.durationSec > 0) CallStats.durationText(c.durationSec) else null,
                editable = true, onClick = { a.onEditItem(item) },
            )
        }
        DayLayout.Kind.CHARGE -> {
            val s = item.ref as ChargeSessionEntity
            val over = chosen(s.id, TimelineEdits.CHARGE)
            Look(
                color = over?.displayColor() ?: MaterialTheme.colorScheme.tertiary, title = "Charging · " + ChargeStats.title(s),
                lines = listOf(ChargeStats.detail(s)),
                icon = over?.icon.orEmpty().ifEmpty { "zap" },
                chip = over?.name, trailing = lengthText(item.endMs - item.startMs), editable = true, onClick = { a.onEditItem(item) },
            )
        }
        DayLayout.Kind.SLEEP -> {
            val n = item.ref as SleepNightEntity
            val over = chosen(n.date, TimelineEdits.SLEEP)
            Look(
                color = (over ?: a.types.byId("Sleep")).displayColor(), title = "Slept " + formatDuration(SleepStats.minutes(n)),
                lines = listOfNotNull(clock(n.startMs) + " → " + clock(n.endMs) + " · " + SleepStats.label(n.source), n.detail.takeIf { it.isNotEmpty() }),
                icon = (over ?: a.types.byId("Sleep")).icon.ifEmpty { "moon" },
                chip = over?.name ?: "Sleep", trailing = null, editable = true, onClick = { a.onEditItem(item) },
            )
        }
        DayLayout.Kind.NAP -> {
            val n = item.ref as com.lifetracker.app.data.HcTimeline.Nap
            val sleep = a.types.byId("Sleep")
            Look(
                color = sleep.displayColor(), title = "Nap",
                lines = listOf(clock(n.startMs) + " → " + clock(n.endMs) + " · asleep " + formatDuration(n.asleepMin) + " · from your band"),
                icon = sleep.icon.ifEmpty { "moon" },
                chip = "Sleep", trailing = lengthText(item.endMs - item.startMs), editable = false, onClick = {},
            )
        }
        DayLayout.Kind.WORKOUT -> {
            val w = item.ref as com.lifetracker.app.data.HcTimeline.Workout
            val exercise = a.types.byId("Exercise")
            val facts = listOfNotNull(
                w.distanceM?.let { String.format(java.util.Locale.US, "%.2f km", it / 1000.0) },
                w.avgHr?.let { "average $it bpm" },
                w.kcal?.let { "$it kcal" },
            )
            Look(
                color = exercise.displayColor(), title = w.title,
                lines = listOf((listOf(clock(w.startMs) + " → " + clock(w.endMs)) + facts + listOf("from your band")).joinToString(" · ")),
                icon = when (com.lifetracker.app.data.HcTimeline.travelMode(w.type)) {
                    "cycle" -> "bike"
                    "walk" -> "footprints"
                    "run" -> "activity"
                    else -> exercise.icon.ifEmpty { "dumbbell" }
                },
                chip = "Workout", trailing = lengthText(item.endMs - item.startMs), editable = false, onClick = { a.onWorkout(w.id) },
            )
        }
        DayLayout.Kind.TODO -> {
            val t = item.ref as TodoEntity
            val first = t.text.trim().split('\n').first().ifBlank { "To-do" }
            Look(
                color = MaterialTheme.colorScheme.primary, title = first,
                lines = listOfNotNull(
                    "To do",
                    a.projectNames[t.project]?.takeIf { it.isNotBlank() },
                    t.estimate?.takeIf { it > 0 }?.let { formatDuration(it) },
                ).joinToString(" · ").let { listOf(it) },
                chip = null, trailing = if (t.done) "done" else null, editable = false, struck = t.done, onClick = { a.onTodo(t) },
            )
        }
        DayLayout.Kind.NOTE -> {
            val n = item.ref as NoteEntity
            val first = n.text.trim().split('\n').first().ifBlank { "Note" }
            val kind = listOf("Note", "Planned", "Completed").getOrElse(n.type) { "Note" }
            Look(
                color = quiet, title = first,
                lines = listOf(listOfNotNull(kind, a.habitNames[n.habitId]?.takeIf { it.isNotBlank() }).joinToString(" · ")),
                chip = null, trailing = null, editable = false, onClick = null,
            )
        }
    }
}

/** A thin line across a row that has been opened. */
@Composable
private fun OpenDivider() {
    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(LocalPaper.current.line.copy(alpha = 0.6f)))
}

/** The small quiet bolt that says the phone was charging during a row. */
@Composable
private fun ChargeBolt() {
    Icon(
        painter = painterResource(R.drawable.ic_p_bolt),
        contentDescription = "Phone was charging",
        modifier = Modifier.size(12.dp),
        tint = LocalPaper.current.ink2.copy(alpha = 0.75f),
    )
}

/** "Instagram 16m, Brave 4m, +2 more": the apps of a phone stretch, longest first. */
internal fun appSummary(apps: List<UsageDays.AppUse>, show: Int = 3): String {
    val shown = apps.take(show).joinToString(", ") {
        it.label + " " + formatDuration(((it.activeMs + 30_000L) / 60_000L).toInt().coerceAtLeast(1))
    }
    return if (apps.size > show) shown + ", +" + (apps.size - show) + " more" else shown
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ThingCard(
    item: DayLayout.Item,
    look: Look,
    chargedMs: Long,
    drag: StayDrag? = null,
    /** The drag keys of the phone periods next to this one, the only ones it can be dragged onto. */
    near: List<String> = emptyList(),
    onJoin: (String) -> Unit = {},
) {
    val paper = LocalPaper.current
    val dragKey = PHONE_DRAG + item.key
    val draggable = drag != null && near.isNotEmpty()
    val dragged = drag != null && drag.key == dragKey
    val shape = Wobble.Small
    var open by remember { mutableStateOf(false) }
    val details = look.lines.filter { it.isNotBlank() }
    // A to-do opens (ticks off) in one tap, as before.
    val hasMore = item.kind != DayLayout.Kind.TODO && (details.isNotEmpty() || look.chip != null)
    val moment = !item.showEnd || item.endMs <= item.startMs
    val meta = listOfNotNull(
        look.trailing,
        if (moment) clock(item.startMs) else range(item.startMs, item.endMs),
        look.summary,
        if (look.chip != null && !look.hint) look.chip else null,
    ).joinToString(" · ")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { drag?.coordinates?.put(dragKey, it) }
            .graphicsLayer { translationY = if (dragged) drag?.dy ?: 0f else 0f }
            .background(if (drag != null && drag.over == dragKey) paper.sun.copy(alpha = 0.35f) else paper.surface, shape)
            .penOutline(shape, paper.line)
            .clip(shape)
            .combinedClickable(
                onClick = {
                    if (hasMore) {
                        open = !open
                    } else {
                        look.onClick?.invoke()
                    }
                },
                // Holding a row opens the full edit page, except a phone period, where holding starts a drag onto its neighbour
                // (its Edit button is inside the open row).
                onLongClick = { if (look.editable && !draggable) look.onClick?.invoke() },
            )
            .pointerInput(dragKey, near) {
                if (drag == null || near.isEmpty()) return@pointerInput
                detectDragGesturesAfterLongPress(
                    onDragStart = { offset ->
                        drag.key = dragKey
                        drag.dy = 0f
                        drag.over = null
                        drag.startY = (drag.windowTop(dragKey) ?: 0f) + offset.y
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        drag.dy += amount.y
                        val y = drag.startY + drag.dy
                        drag.over = near.firstOrNull { drag.contains(it, y) }
                    },
                    onDragEnd = {
                        val target = drag.over
                        drag.reset()
                        if (target != null) onJoin(target)
                    },
                    onDragCancel = { drag.reset() },
                )
            },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = ROW_MIN).padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (look.icon.isNotEmpty()) IconGlyph(icon = look.icon, tint = look.color, size = 20.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = look.title,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Bold,
                    textDecoration = if (look.struck) TextDecoration.LineThrough else null,
                    color = if (look.struck) paper.ink2 else paper.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(text = meta, fontSize = 11.sp, lineHeight = 14.sp, color = paper.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (chargedMs > 0L) ChargeBolt()
            if (hasMore) {
                Icon(
                    painter = painterResource(if (open) R.drawable.ic_chevrons_downup else R.drawable.ic_chevrons_updown),
                    contentDescription = if (open) "Close" else "Open",
                    modifier = Modifier.size(14.dp),
                    tint = paper.ink2,
                )
            }
        }
        if (open) {
            OpenDivider()
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                details.forEach { Text(text = it, fontSize = 11.sp, lineHeight = 15.sp, color = paper.ink2) }
                if (chargedMs > 0L) {
                    Text(text = "Phone was charging for " + lengthText(chargedMs) + " of this", fontSize = 11.sp, lineHeight = 15.sp, color = paper.ink2)
                }
                Row(
                    modifier = Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (look.chip != null) {
                        Text(
                            text = look.chip,
                            modifier = Modifier
                                .background(look.color.copy(alpha = 0.18f), RoundedCornerShape(50))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            color = paper.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (look.onClick != null) {
                        PaperPill(if (look.editable) "Edit" else "Open", false, { look.onClick.invoke() })
                    }
                }
            }
        }
    }
}

/** Offline, Phone off and No data: one small soft grey line, no outline and no button. Opening it shows Fill in. */
@Composable
private fun GapCard(gap: DayLayout.Gap, a: DayActions) {
    val paper = LocalPaper.current
    var open by remember { mutableStateOf(false) }
    val name = when (gap.kind) {
        DayLayout.GapKind.OFFLINE -> "Offline"
        DayLayout.GapKind.PHONE_OFF -> "Phone off"
        DayLayout.GapKind.NO_DATA -> "No data"
    }
    Column(modifier = Modifier.fillMaxWidth().clip(Wobble.Small).clickable { open = !open }) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = GAP_MIN).padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = name + " · " + lengthText(gap.knownMs) + " · " + range(gap.startMs, gap.endMs),
                modifier = Modifier.weight(1f),
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = paper.ink2.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (open) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(text = gap.note, fontSize = 11.sp, lineHeight = 15.sp, color = paper.ink2)
                val parts = gap.parts
                if (parts.size > 1) {
                    parts.forEach { (s, e) ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = lengthText(e - s) + " · " + range(s, e),
                                modifier = Modifier.weight(1f),
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                color = paper.ink2,
                            )
                            PaperPill("+ Fill in", false, { a.onFillIn(s, e) })
                        }
                    }
                } else {
                    PaperPill("+ Fill in", false, { a.onFillIn(gap.startMs, gap.endMs) })
                }
            }
        }
    }
}

/** Chip label, then the mode id it sets. */
internal val QUICK_MODES = listOf(
    "Walked" to "walk", "Cycled" to "cycle", "Bus" to "bus", "Drove" to "car",
    "Auto" to "auto", "Metro" to "train", "Train" to "train",
)

@Composable
private fun TravelCard(t: DayLayout.Travel, a: DayActions) {
    val paper = LocalPaper.current
    val trip = t.trip
    val unknown = TripModes.styledUnknown(trip)
    var picking by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    val length = lengthText(t.endMs - t.startMs)
    val title = TripModes.title(trip)
    val stopsText = if (t.stops.isEmpty()) "" else " · " + t.stops.size + (if (t.stops.size == 1) " stop" else " stops")
    val numbers = when {
        trip == null -> length + if (t.straightLineM > 0) " · about " + TripRules.distanceText(t.straightLineM) else ""
        // A trip that is only your own answer has no readings: say so instead of showing a distance as if it were the route.
        !t.routeKnown -> length + " · no record of the route"
        else -> length + " · " + TripRules.distanceText(t.distanceM) + stopsText
    }
    val shape = Wobble.Small
    val asks = a.askHowTravelled && TripModes.asksHow(trip) && (trip != null || (t.from != null && t.to != null))
    Column(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (unknown) paper.sun.copy(alpha = 0.14f).compositeOver(paper.surface) else paper.surface, shape)
                .penOutline(shape, if (unknown) paper.sun else paper.line, width = if (unknown) 1.5.dp else 1.25.dp)
                .clip(shape)
                .clickable {
                    if (trip != null && t.routeKnown) a.onShowTrip(trip)
                },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = ROW_MIN).padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        // The green dot says the way of travel is yours, not a guess.
                        if (TripModes.isYours(trip)) {
                            Box(modifier = Modifier.size(8.dp).background(Color(0xFF3F9B6B), CircleShape))
                        }
                        Text(text = title, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, color = paper.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        text = numbers + " · " + range(t.startMs, t.endMs) + " · " + tripEnd(t.fromName) + " to " + tripEnd(t.toName),
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        color = paper.ink2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                // A journey with an unknown way of travel shows its suggestions at once (as in the demo), so there is nothing to open.
                if (trip != null) {
                    Icon(
                        painter = painterResource(R.drawable.ic_edit),
                        contentDescription = "Change how you travelled",
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { if (!unknown) picking = true else open = !open }
                            .padding(8.dp)
                            .size(14.dp),
                        tint = paper.ink2,
                    )
                }
            }
            if (t.stops.isNotEmpty()) {
                Text(
                    text = "Stops: " + t.stops.joinToString(", ") { tripEnd(it.name) + " " + clock(it.startMs) },
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    color = paper.ink2,
                    modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 6.dp),
                )
            }
            if (open || asks) {
                OpenDivider()
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (asks) {
                        Text(
                            text = if (trip == null) {
                                "How did you go? The phone has no record of the way, so the distance is a straight line" +
                                    (if (t.straightLineM > 0) " of " + TripRules.distanceText(t.straightLineM) else "") + "."
                            } else {
                                if (t.routeKnown) "How did you go? Distance is worked out from the position readings."
                                else "How did you go? The phone has no record of the route, so " + TripRules.distanceText(t.distanceM) + " is a straight line."
                            },
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = paper.ink2,
                        )
                        ChipFlow() {
                            QUICK_MODES.forEach { (label, mode) ->
                                PaperPill(label, false, {
                                    if (trip == null) a.onUnknownJourney(t, mode) else t.legs.ifEmpty { listOf(trip) }.forEach { leg -> a.onTripMode(leg, mode) }
                                })
                            }
                        }
                    }
                    if (trip != null) {
                        PaperPill("Edit time and category", false, { open = false; a.onEditTrip(trip) })
                    }
                }
            }
        }
    }
    if (picking && trip != null) {
        ModeSheet(
            trip = trip,
            fromName = t.fromName,
            toName = t.toName,
            current = if (trip.modeSource == "you") trip.mode else "",
            onPick = { mode -> t.legs.ifEmpty { listOf(trip) }.forEach { leg -> a.onTripMode(leg, mode) }; picking = false },
            onDismiss = { picking = false },
            onEdit = { picking = false; a.onEditTrip(trip) },
        )
    }
}
