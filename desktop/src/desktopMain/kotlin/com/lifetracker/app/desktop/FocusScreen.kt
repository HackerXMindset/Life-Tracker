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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.data.FocusState
import com.lifetracker.app.data.FocusTimer
import com.lifetracker.app.focus.FocusDesk
import com.lifetracker.app.focus.FocusMath
import com.lifetracker.app.focus.FocusReport
import com.lifetracker.app.focus.Kept
import com.lifetracker.app.focus.Span
import com.lifetracker.app.timeline.CategoryRules
import com.lifetracker.app.timeline.DayEdit
import com.lifetracker.app.timeline.DayEdits
import com.lifetracker.app.timeline.Segment
import com.lifetracker.app.tracking.Block
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperSegmented
import com.lifetracker.app.ui.theme.Wobble
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the buttons on the Focus page do. */
data class FocusActions(
    val start: (String, Int, Int) -> Unit = { _, _, _ -> },
    val pause: () -> Unit = {},
    val resume: () -> Unit = {},
    val addMinute: () -> Unit = {},
    val advance: () -> Unit = {},
    val end: () -> Unit = {},
    /** Start a session for a habit: its id, its name, minutes and break. */
    val startFor: (String, String, Int, Int) -> Unit = { _, _, _, _ -> },
)

private val LENGTHS = listOf("25 min" to 25, "50 min" to 50, "90 min" to 90, "Stopwatch" to 0)
private val BREAKS = listOf("No break" to 0, "5 min" to 5, "10 min" to 10)
private val WHEN = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale.ENGLISH)
private const val SHOWN = 10

/** The timer, and for each session what was in front while it ran. Nothing is blocked. */
@Composable
fun FocusPage(
    focus: FocusDesk.State,
    actions: FocusActions,
    loadDay: suspend (LocalDate, Block?) -> List<Segment>,
    now: Block?,
    modifier: Modifier = Modifier,
    rules: CategoryRules = CategoryRules(),
    edits: List<DayEdit> = emptyList(),
    zone: ZoneId = ZoneId.systemDefault(),
) {
    val p = LocalPaper.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        val running = focus.running
        if (running == null) {
            SetupCard(actions.start)
        } else {
            RunningCard(running.state, focus.nowMs, actions)
            if (!running.state.isBreak) {
                PaperCard(Modifier.fillMaxWidth()) {
                    Text("So far", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
                    Spacer(Modifier.height(6.dp))
                    // Looked up again every ten seconds; the clock above moves every second.
                    Report(running.spans(focus.nowMs), focus.nowMs / 10_000, loadDay, now, rules, edits, zone)
                }
            }
        }
        focus.message?.let { Text(it, fontSize = 13.sp, color = p.ink2, modifier = Modifier.testTag("focus-message")) }
        if (focus.saveFailed) Text("Could not save the focus session to disk.", fontSize = 13.sp, color = p.bad)
        History(focus.kept, loadDay, now, rules, edits, zone)
    }
}

@Composable
private fun SetupCard(onStart: (String, Int, Int) -> Unit) {
    val p = LocalPaper.current
    var label by remember { mutableStateOf("") }
    var length by remember { mutableStateOf(0) }
    var own by remember { mutableStateOf("") }
    var rest by remember { mutableStateOf(0) }
    val ownMinutes = own.trim().toIntOrNull()?.takeIf { it in 1..600 }
    val minutes = ownMinutes ?: LENGTHS[length].second
    PaperCard(Modifier.fillMaxWidth()) {
        Text("Start a focus session", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        Text("Nothing is blocked. Afterwards you see what pulled you away.", fontSize = 13.sp, color = p.ink2)
        Spacer(Modifier.height(12.dp))
        Field(label, { label = it.take(80) }, "What are you working on? (optional)", "focus-label")
        Spacer(Modifier.height(10.dp))
        PaperSegmented(LENGTHS.map { it.first }, length, { length = it; own = "" })
        Spacer(Modifier.height(8.dp))
        Field(own, { own = it.filter(Char::isDigit).take(3) }, "Or your own minutes", "focus-own")
        if (minutes > 0) {
            Spacer(Modifier.height(8.dp))
            PaperSegmented(BREAKS.map { it.first }, rest, { rest = it })
        }
        Spacer(Modifier.height(12.dp))
        PaperButton(
            if (minutes > 0) "Start $minutes min" else "Start stopwatch",
            onClick = { onStart(label, minutes, if (minutes > 0) BREAKS[rest].second else 0) },
            modifier = Modifier.testTag("focus-start"),
        )
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, hint: String, tag: String) {
    val p = LocalPaper.current
    Box(
        Modifier.fillMaxWidth().height(40.dp).background(p.bg, Wobble.Small).border(1.5.dp, p.pen, Wobble.Small).padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) Text(hint, fontSize = 14.sp, color = p.ink2)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = p.ink, fontSize = 14.sp),
            cursorBrush = SolidColor(p.ink),
            modifier = Modifier.fillMaxWidth().testTag(tag),
        )
    }
}

@Composable
private fun RunningCard(state: FocusState, nowMs: Long, actions: FocusActions) {
    val p = LocalPaper.current
    PaperCard(Modifier.fillMaxWidth()) {
        Text(FocusText.phase(state), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink, modifier = Modifier.testTag("focus-phase"))
        if (state.label.isNotEmpty()) Text(state.label, fontSize = 14.sp, color = p.ink2)
        Text(
            FocusTimer.clock(FocusTimer.displaySeconds(state, nowMs)),
            fontWeight = FontWeight.Bold, fontSize = 48.sp, color = p.ink, modifier = Modifier.testTag("focus-clock"),
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.awaiting) {
                PaperButton("Continue", onClick = actions.advance, small = true, modifier = Modifier.testTag("focus-advance"))
            } else {
                if (FocusTimer.isRunning(state)) {
                    PaperButton("Pause", onClick = actions.pause, small = true, modifier = Modifier.testTag("focus-pause"))
                } else {
                    PaperButton("Resume", onClick = actions.resume, small = true, modifier = Modifier.testTag("focus-resume"))
                }
                if (!FocusTimer.isFlow(state)) {
                    PaperButton("+1 min", onClick = actions.addMinute, style = PaperButtonStyle.Ghost, small = true, modifier = Modifier.testTag("focus-add"))
                }
                if (FocusTimer.isPomodoro(state)) {
                    PaperButton(
                        if (state.isBreak) "Skip break" else "Take the break now",
                        onClick = actions.advance, style = PaperButtonStyle.Ghost, small = true, modifier = Modifier.testTag("focus-advance"),
                    )
                }
            }
            PaperButton("End", onClick = actions.end, style = PaperButtonStyle.Danger, small = true, modifier = Modifier.testTag("focus-end"))
        }
    }
}

@Composable
private fun History(
    kept: List<Kept>,
    loadDay: suspend (LocalDate, Block?) -> List<Segment>,
    now: Block?,
    rules: CategoryRules,
    edits: List<DayEdit>,
    zone: ZoneId,
) {
    val p = LocalPaper.current
    // The newest is open until another is picked. A new session takes its place.
    var picked by remember(kept.firstOrNull()?.session?.id) { mutableStateOf(kept.firstOrNull()?.session?.id) }
    PaperCard(Modifier.fillMaxWidth()) {
        Text("Sessions", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        if (kept.isEmpty()) Text("None yet.", fontSize = 13.sp, color = p.ink2, modifier = Modifier.testTag("focus-none"))
        kept.take(SHOWN).forEach { k ->
            val s = k.session
            val open = s.id == picked
            Spacer(Modifier.height(8.dp))
            Column(
                Modifier.fillMaxWidth()
                    .background(if (open) p.surface2 else p.surface, Wobble.Small)
                    .clickable { picked = if (open) null else s.id }
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("session-${s.id}"),
            ) {
                Text(FocusText.line(k, zone), fontSize = 14.sp, color = p.ink)
                if (open) {
                    Spacer(Modifier.height(6.dp))
                    Report(k.spans, 0, loadDay, now, rules, edits, zone)
                }
            }
        }
    }
}

/** Reads the days the [spans] touch and says what was in front. [refresh] makes it read again while a session is going on. */
@Composable
private fun Report(
    spans: List<Span>,
    refresh: Long,
    loadDay: suspend (LocalDate, Block?) -> List<Segment>,
    now: Block?,
    rules: CategoryRules,
    edits: List<DayEdit>,
    zone: ZoneId,
) {
    val p = LocalPaper.current
    fun date(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    var segments by remember { mutableStateOf<List<Segment>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(spans.firstOrNull()?.startMs, refresh, edits) {
        try {
            val days = spans.flatMap { listOf(date(it.startMs), date(it.endMs - 1)) }.distinct()
            segments = days.flatMap { DayEdits.apply(loadDay(it, now), edits) }
            error = null
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: e.javaClass.simpleName
        }
    }
    error?.let { Text("Could not read the record: $it", fontSize = 13.sp, color = p.bad) }
    val read = segments ?: return
    val report = FocusMath.report(spans, read, rules)
    Column(Modifier.testTag("focus-report")) {
        FocusText.report(report).forEach { Text(it, fontSize = 13.sp, color = p.ink) }
        if (report.distractions.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(
                "Distractions are Movies and shows, Friends, Shopping, and Screen and leisure. Change a label on Timeline.",
                fontSize = 12.sp, color = p.ink2,
            )
        }
    }
}

/** The words of the Focus page, apart from the screen so they can be tested. */
object FocusText {
    fun phase(s: FocusState): String = when {
        s.awaiting -> "Break over"
        s.isBreak -> if (FocusTimer.isLongBreak(s)) "Long break" else "Break"
        FocusTimer.isFlow(s) -> "Stopwatch"
        FocusTimer.isPomodoro(s) -> "Focus, round ${s.round}"
        else -> "Focus"
    }

    fun line(k: Kept, zone: ZoneId): String {
        val s = k.session
        val started = Instant.ofEpochMilli(s.startedAtMillis).atZone(zone).format(WHEN)
        // When it really began, when known: a pause moves the phone's "started" later.
        val first = k.spans.firstOrNull()?.let { Instant.ofEpochMilli(it.startMs).atZone(zone).format(WHEN) } ?: started
        val label = if (s.label.isEmpty()) "" else ", ${s.label}"
        return "$first, ${TrackingText.duration(s.seconds * 1000L)}$label" + if (s.completed) "" else " (stopped early)"
    }

    fun report(r: FocusReport): List<String> = buildList {
        add("Focus apps and sites: ${TrackingText.duration(r.focusMs)}")
        if (r.distractions.isEmpty()) {
            add("No distractions recorded.")
        } else {
            add("Distractions: ${TrackingText.duration(r.distractionMs)}, ${r.visits} ${if (r.visits == 1) "time" else "times"}")
            r.distractions.take(5).forEach { add("    ${it.name}: ${TrackingText.duration(it.ms)}") }
        }
        if (r.otherMs >= 60_000) add("Not sorted: ${TrackingText.duration(r.otherMs)}")
        if (r.awayMs >= 60_000) add("Away or not recorded: ${TrackingText.duration(r.awayMs)}")
    }
}
