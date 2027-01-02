package com.lifetracker.app.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.lifetracker.app.data.HabitCalendar
import com.lifetracker.app.data.HabitEditor
import com.lifetracker.app.data.HabitEntity
import com.lifetracker.app.data.HabitForm
import com.lifetracker.app.data.HabitMode
import com.lifetracker.app.data.HabitNotes
import com.lifetracker.app.data.HabitPauses
import com.lifetracker.app.data.HabitPlan
import com.lifetracker.app.data.HabitStats
import com.lifetracker.app.habits.Board
import com.lifetracker.app.habits.HabitBoard
import com.lifetracker.app.habits.HabitCard
import com.lifetracker.app.habits.Tapped
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperPill
import com.lifetracker.app.ui.theme.Wobble
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The last thing that can be taken back. */
private class TakeBack(val words: String, val run: suspend () -> Unit)

/** The form on screen: a new habit ([habit] null) or one being changed. */
internal class Editing(val habit: HabitEntity?, val form: HabitForm)

/** The Habits page: today's count and the Classic cards, one for each habit, with its week, month or year. */
@Composable
fun HabitsScreen(
    board: HabitBoard,
    modifier: Modifier = Modifier,
    reminders: Boolean = true,
    onReminders: (Boolean) -> Unit = {},
    mode: HabitMode = HabitMode.Month,
    onMode: (HabitMode) -> Unit = {},
    weigh: Boolean = false,
    onWeigh: (Boolean) -> Unit = {},
    /** Starts focusing on a habit (habit, minutes, break) and says what happened. Null when there is no timer. */
    onFocus: ((HabitEntity, Int, Int) -> String)? = null,
) {
    val p = LocalPaper.current
    val scope = rememberCoroutineScope()
    var takeBack by remember { mutableStateOf<TakeBack?>(null) }
    var said by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Editing?>(null) }
    var showArchived by remember { mutableStateOf(false) }
    // The card whose More part is open, and the day picked there.
    var opened by remember { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf<LocalDate?>(null) }
    // The card being dragged, how far it has gone, and every card's height to know where it lands.
    var dragging by remember { mutableStateOf<String?>(null) }
    var dragBy by remember { mutableFloatStateOf(0f) }
    val heights = remember { HashMap<String, Int>() }
    val notes by remember(board) { board.watchNotes() }.collectAsState(emptyList())

    fun act(work: suspend () -> Unit) {
        scope.launch {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                said = "Could not save: ${e.message ?: e.javaClass.simpleName}."
            }
        }
    }

    fun tapped(habit: HabitEntity, result: Tapped) {
        said = result.refusal
        result.change?.let { change -> takeBack = TakeBack("Changed ${habit.name}, ${change.date}.") { board.putBack(change) } }
    }

    val flow = remember(board) { board.watch() }
    val state by flow.collectAsState(null)
    val shown: Board = state ?: return
    val gap = with(LocalDensity.current) { 14.dp.roundToPx() }

    fun place(habit: HabitEntity, to: Int) = act {
        val was = board.place(habit, to)
        if (was != null) {
            said = null
            takeBack = TakeBack("Moved ${habit.name}.") { board.place(habit, was) }
        }
    }

    fun archive(habit: HabitEntity) = act {
        board.setArchived(habit, true)
        takeBack = TakeBack("Archived ${habit.name}.") { board.setArchived(habit, false) }
    }

    fun delete(habit: HabitEntity) = act {
        val at = board.delete(habit)
        takeBack = TakeBack("Deleted ${habit.name}.") { board.restore(habit, at) }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PaperCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    val weighable = shown.cards.any { HabitEditor.difficultyOf(it.habit.raw) > 0 }
                    val t = if (!weigh) shown.progress else HabitCalendar.todayProgress(
                        shown.cards.map { it.rules }, shown.today, shown.cards.map { HabitEditor.difficultyOf(it.habit.raw) },
                    )
                    Text(
                        if (t.total == 0) "Nothing due today" else "${t.done} of ${t.total} done today",
                        fontWeight = FontWeight.Bold, fontSize = 16.sp, color = p.ink, modifier = Modifier.testTag("habits-today"),
                    )
                    Spacer(Modifier.height(8.dp))
                    Bar(t.ratio, p.ink, Modifier.fillMaxWidth())
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PaperPill(if (reminders) "Reminders on" else "Reminders off", reminders, { onReminders(!reminders) }, Modifier.testTag("habits-reminders"))
                        Text("They ring while Kairos is running.", fontSize = 12.sp, color = p.ink2)
                        if (weighable) PaperPill("Weigh by difficulty", weigh, { onWeigh(!weigh) }, Modifier.testTag("habits-weigh"))
                    }
                }
                Spacer(Modifier.width(16.dp))
                PaperButton("New habit", { editing = Editing(null, HabitForm()); said = null }, Modifier.testTag("habit-new"), small = true)
            }
        }
        if (shown.cards.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HabitMode.entries.forEach { view -> PaperPill(view.label, view == mode, { onMode(view) }, Modifier.testTag("habits-view-${view.label}")) }
            }
        }
        said?.let { Text(it, fontSize = 13.sp, color = p.bad, modifier = Modifier.testTag("habits-said")) }
        takeBack?.let { u ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(u.words, fontSize = 13.sp, color = p.ink)
                PaperButton("Undo", { takeBack = null; act(u.run) }, Modifier.testTag("habits-undo"), style = PaperButtonStyle.Ghost, small = true)
            }
        }
        editing?.let { form ->
            HabitFormCard(
                form,
                save = { typed, problem ->
                    act {
                        val wrong = board.save(typed, form.habit)
                        problem(wrong)
                        if (wrong == null) {
                            editing = null
                            takeBack = null
                        }
                    }
                },
                cancel = { editing = null },
                archive = { habit ->
                    editing = null
                    archive(habit)
                },
                delete = { habit ->
                    editing = null
                    delete(habit)
                },
            )
        }
        if (shown.cards.isEmpty()) {
            PaperCard(Modifier.fillMaxWidth(), shadow = false) {
                Text("No habits yet. Press New habit.", fontSize = 13.sp, color = p.ink2, modifier = Modifier.testTag("habits-empty"))
            }
        }
        shown.cards.forEachIndexed { index, card -> key(card.habit.id) {
            val habit = card.habit
            val open = opened == habit.id
            val day = picked?.takeIf { open && !it.isAfter(shown.today) } ?: shown.today
            /** Changes one part of the habit's record and offers to take it back. */
            fun change(words: String, key: String, work: suspend () -> String) = act {
                val before = work()
                said = null
                takeBack = TakeBack(words) { board.undoRecord(habit.id, key, before) }
            }
            val held = dragging == habit.id
            val menu = {
                val paused = HabitPauses.isPaused(habit.raw)
                val tick = when {
                    habit.kind == HabitStats.KIND_RELAPSE -> "Log a relapse today"
                    habit.kind == HabitStats.KIND_COUNTED || card.rules.tracking -> "Add to today"
                    card.doneToday -> "Untick today"
                    else -> "Tick today"
                }
                listOfNotNull(
                    MenuChoice(tick) { act { tapped(habit, board.tap(habit, shown.today)) } },
                    MenuChoice(if (open) "Close details" else "Open details") { opened = if (open) null else habit.id; picked = null },
                    MenuChoice("Edit habit") { editing = Editing(habit, HabitEditor.formFrom(habit)); said = null },
                    MenuChoice("Move up") { place(habit, index - 1) }.takeIf { index > 0 },
                    MenuChoice("Move down") { place(habit, index + 1) }.takeIf { index < shown.cards.lastIndex },
                    MenuChoice("Move to top") { place(habit, 0) }.takeIf { index > 1 },
                    MenuChoice("Move to bottom") { place(habit, shown.cards.lastIndex) }.takeIf { index < shown.cards.lastIndex - 1 },
                    MenuChoice(if (paused) "Resume habit" else "Pause habit") {
                        change(if (paused) "Resumed ${habit.name}." else "Paused ${habit.name}.", "vacations") { board.setPaused(habit, !paused) }
                    },
                    MenuChoice("Archive habit") { archive(habit) },
                    MenuChoice("Delete habit") { delete(habit) },
                )
            }
            val grip: (@Composable () -> Unit)? = if (shown.cards.size < 2) null else {
                {
                    DragHandle(
                        "habit-drag-${habit.name}",
                        onStart = { dragging = habit.id; dragBy = 0f },
                        onDrag = { dragBy += it },
                        onDrop = {
                            val to = landing(shown.cards.map { heights[it.habit.id] ?: 0 }, index, dragBy, gap)
                            dragging = null
                            if (to != index) place(habit, to)
                        },
                        onCancel = { dragging = null },
                    )
                }
            }
            Card(
                card, shown.today, mode, open,
                modifier = Modifier.onSizeChanged { heights[habit.id] = it.height }.zIndex(if (held) 1f else 0f)
                    .graphicsLayer { translationY = if (held) dragBy else 0f; alpha = if (held) 0.9f else 1f },
                menu = menu, grip = grip,
                onDay = { d -> act { tapped(habit, board.tap(habit, d)) } },
                onPick = { d -> opened = habit.id; picked = d },
                onStep = { step -> act { tapped(habit, board.tapStep(habit, step)) } },
                onEdit = { editing = Editing(habit, HabitEditor.formFrom(habit)); said = null },
                onMore = { opened = if (open) null else habit.id; picked = null },
            ) {
                HabitMore(
                    card, shown.today, day, HabitNotes.forHabit(notes, habit.id),
                    MoreActions(
                        pick = { picked = it },
                        focus = onFocus?.let { start ->
                            { minutes, rest ->
                                said = start(habit, minutes, rest)
                                act { board.rememberFocus(habit, minutes, rest) }
                            }
                        },
                        pause = { on -> change(if (on) "Paused ${habit.name}." else "Resumed ${habit.name}.", "vacations") { board.setPaused(habit, on) } },
                        pauseFor = { days -> change("Paused ${habit.name} for $days days.", "vacations") { board.pauseFor(habit, days) } },
                        pauseDay = { d -> change("Changed the pause on $d.", "vacations") { board.togglePauseDay(habit, d) } },
                        restDays = { days -> change("Changed the rest days.", "restDays") { board.setRestDays(habit, days) } },
                        reason = { d, words -> act { board.setMissReason(habit, d, words) } },
                        amount = { d, value -> act { tapped(habit, board.setAmount(habit, d, value)) } },
                        clear = { d -> act { tapped(habit, board.clearDay(habit, d)) } },
                        addNote = { d, text -> act { board.addNote(habit, d, text) } },
                        editNote = { note, text -> act { board.editNote(note, text) } },
                    ),
                )
            }
        } }
        if (shown.archived.isNotEmpty()) {
            PaperButton(
                if (showArchived) "Hide archived" else "Archived (${shown.archived.size})",
                { showArchived = !showArchived }, Modifier.testTag("habits-archived"), style = PaperButtonStyle.Ghost, small = true,
            )
            if (showArchived) {
                shown.archived.forEach { habit ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(habit.name, fontSize = 13.sp, color = p.ink)
                        PaperButton(
                            "Show again", { act { board.setArchived(habit, false) } },
                            Modifier.testTag("habit-unarchive-${habit.name}"), style = PaperButtonStyle.Ghost, small = true,
                        )
                    }
                }
            }
        }
    }
}

internal fun amount(value: Double): String =
    if (value == Math.floor(value)) value.toLong().toString() else String.format(Locale.ROOT, "%.1f", value)

/** The line under a habit's name: streak or last check, today's amount, steps, category. */
internal fun metaLine(card: HabitCard): String {
    val habit = card.habit
    val unit = if (habit.unitLabel.isBlank()) "" else " ${habit.unitLabel}"
    val parts = mutableListOf<String>()
    if (card.paused) parts += "Paused"
    parts += if (card.rules.tracking) {
        "Last ${card.lastCheck} · Week ${amount(card.weekTotal)} · Month ${amount(card.monthTotal)}"
    } else {
        "Streak ${card.streakText}"
    }
    if (card.steps.isNotEmpty()) {
        parts += "${card.tickedToday.size}/${card.steps.size} steps"
    } else if (habit.kind == HabitStats.KIND_COUNTED && !card.rules.tracking) {
        parts += if (habit.target > 0) "${amount(card.todayCount)}/${amount(habit.target)}$unit" else "${amount(card.todayCount)}$unit today"
    }
    if (habit.category.isNotEmpty()) parts += habit.category
    return parts.joinToString("  ·  ")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Card(
    card: HabitCard,
    today: LocalDate,
    mode: HabitMode,
    open: Boolean,
    modifier: Modifier,
    menu: () -> List<MenuChoice>,
    grip: (@Composable () -> Unit)?,
    onDay: (LocalDate) -> Unit,
    onPick: (LocalDate) -> Unit,
    onStep: (String) -> Unit,
    onEdit: () -> Unit,
    onMore: () -> Unit,
    more: @Composable () -> Unit,
) {
    val p = LocalPaper.current
    val habit = card.habit
    val accent = Color(habit.color.toInt())
    PaperCard(modifier.fillMaxWidth(), shadow = false) {
        // Only the top line has the menu: a right click on a day below picks that day.
        RightClickMenu(menu) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (grip != null) {
                    grip()
                    Spacer(Modifier.width(6.dp))
                }
                Glyph(habit, accent, 46.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(habit.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(metaLine(card), fontSize = 13.sp, color = p.ink2, modifier = Modifier.testTag("habit-meta-${habit.name}"))
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Bar(card.consistency / 100f, accent, Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Text("${card.consistency}%", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.ink2)
                    }
                }
                Spacer(Modifier.width(14.dp))
                PaperButton(if (open) "Less" else "More", onMore, Modifier.testTag("habit-more-${habit.name}"), style = PaperButtonStyle.Ghost, small = true)
                Spacer(Modifier.width(8.dp))
                PaperButton("Edit", onEdit, Modifier.testTag("habit-edit-${habit.name}"), style = PaperButtonStyle.Ghost, small = true)
                Spacer(Modifier.width(8.dp))
                val relapse = habit.kind == HabitStats.KIND_RELAPSE
                val counted = habit.kind == HabitStats.KIND_COUNTED
                PaperButton(
                    when {
                        relapse -> "Log relapse"
                        card.doneToday -> "✓"
                        counted || card.rules.tracking -> "+"
                        else -> "○"
                    },
                    { onDay(today) },
                    Modifier.testTag("habit-tick-${habit.name}"),
                    style = if (card.doneToday && !relapse) PaperButtonStyle.Dark else PaperButtonStyle.Ghost,
                    small = true,
                )
            }
        }
        if (card.steps.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                card.steps.forEach { step ->
                    PaperPill(step.title, step.id in card.tickedToday, { onStep(step.id) }, Modifier.testTag("habit-step-${step.title}"))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        HabitDays(card, today, accent, mode, onDay, onPick)
        if (open) {
            Spacer(Modifier.height(14.dp))
            more()
        }
    }
}

@Composable
private fun Glyph(habit: HabitEntity, accent: Color, size: Dp) {
    Box(
        Modifier.size(size).background(accent.copy(alpha = 0.18f), Wobble.Small).border(1.25.dp, accent.copy(alpha = 0.45f), Wobble.Small),
        contentAlignment = Alignment.Center,
    ) {
        HabitGlyph(habit.icon.takeIf { it != "target" }.orEmpty(), habit.name, accent, size * 0.55f)
    }
}

@Composable
private fun Bar(ratio: Float, color: Color, modifier: Modifier) {
    val p = LocalPaper.current
    Box(modifier.height(10.dp).clip(Wobble.Small).background(p.surface2)) {
        val filled = ratio.coerceIn(0f, 1f)
        if (filled > 0f) Box(Modifier.fillMaxWidth(filled).fillMaxHeight().background(color))
    }
}
