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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.data.DayKind
import com.lifetracker.app.data.HabitCalendar
import com.lifetracker.app.data.HabitCell
import com.lifetracker.app.data.HabitEditor
import com.lifetracker.app.data.HabitEntity
import com.lifetracker.app.data.HabitForm
import com.lifetracker.app.data.HabitPlan
import com.lifetracker.app.data.HabitReminders
import com.lifetracker.app.data.HabitStats
import com.lifetracker.app.habits.Board
import com.lifetracker.app.habits.HabitBoard
import com.lifetracker.app.habits.HabitCard
import com.lifetracker.app.habits.Tapped
import com.lifetracker.app.plan.ClockText
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperPill
import com.lifetracker.app.ui.theme.Wobble
import java.time.LocalDate
import java.time.format.TextStyle as DayNameStyle
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val PAUSED_BLUE = Color(0xFF5B8DEF)

/** The last thing that can be taken back. */
private class TakeBack(val words: String, val run: suspend () -> Unit)

/** The form on screen: a new habit ([habit] null) or one being changed. */
private class Editing(val habit: HabitEntity?, val form: HabitForm)

/** The Habits page: today's count and the Classic cards, one for each habit, with its week. */
@Composable
fun HabitsScreen(board: HabitBoard, modifier: Modifier = Modifier, reminders: Boolean = true, onReminders: (Boolean) -> Unit = {}) {
    val p = LocalPaper.current
    val scope = rememberCoroutineScope()
    var takeBack by remember { mutableStateOf<TakeBack?>(null) }
    var said by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Editing?>(null) }
    var showArchived by remember { mutableStateOf(false) }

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

    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PaperCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    val t = shown.progress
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
                    }
                }
                Spacer(Modifier.width(16.dp))
                PaperButton("New habit", { editing = Editing(null, HabitForm()); said = null }, Modifier.testTag("habit-new"), small = true)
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
                        if (wrong == null) editing = null
                    }
                },
                cancel = { editing = null },
                archive = { habit ->
                    editing = null
                    act {
                        board.setArchived(habit, true)
                        takeBack = TakeBack("Archived ${habit.name}.") { board.setArchived(habit, false) }
                    }
                },
                delete = { habit ->
                    editing = null
                    act {
                        val at = board.delete(habit)
                        takeBack = TakeBack("Deleted ${habit.name}.") { board.restore(habit, at) }
                    }
                },
            )
        }
        if (shown.cards.isEmpty()) {
            PaperCard(Modifier.fillMaxWidth(), shadow = false) {
                Text("No habits yet. Press New habit.", fontSize = 13.sp, color = p.ink2, modifier = Modifier.testTag("habits-empty"))
            }
        }
        shown.cards.forEach { card ->
            Card(
                card, shown.today,
                onDay = { day -> act { tapped(card.habit, board.tap(card.habit, day)) } },
                onStep = { step -> act { tapped(card.habit, board.tapStep(card.habit, step)) } },
                onEdit = { editing = Editing(card.habit, HabitEditor.formFrom(card.habit)); said = null },
            )
        }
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

private fun amount(value: Double): String =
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
private fun Card(card: HabitCard, today: LocalDate, onDay: (LocalDate) -> Unit, onStep: (String) -> Unit, onEdit: () -> Unit) {
    val p = LocalPaper.current
    val habit = card.habit
    val accent = Color(habit.color.toInt())
    PaperCard(Modifier.fillMaxWidth(), shadow = false) {
        Row(verticalAlignment = Alignment.CenterVertically) {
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
        if (card.steps.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                card.steps.forEach { step ->
                    PaperPill(step.title, step.id in card.tickedToday, { onStep(step.id) }, Modifier.testTag("habit-step-${step.title}"))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Week(card, today, accent, onDay)
    }
}

@Composable
private fun Glyph(habit: HabitEntity, accent: Color, size: Dp) {
    // The phone stores a picture's name ("bookOpen") or an emoji. The pictures are not on the PC yet, so those show the first letter.
    val icon = habit.icon.takeIf { it.isNotEmpty() && it != "target" && it.none { c -> c in 'a'..'z' || c in 'A'..'Z' } }
    Box(
        Modifier.size(size).background(accent.copy(alpha = 0.18f), Wobble.Small).border(1.25.dp, accent.copy(alpha = 0.45f), Wobble.Small),
        contentAlignment = Alignment.Center,
    ) {
        Text(icon ?: habit.name.trim().take(1).uppercase(), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = accent)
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

@Composable
private fun cellColor(cell: HabitCell, accent: Color): Color {
    val p = LocalPaper.current
    val base = p.surface2
    return when (cell.kind) {
        DayKind.DONE, DayKind.PARTIAL -> lerp(accent.copy(alpha = 0.4f), accent, cell.ratio)
        DayKind.COVERED -> accent.copy(alpha = 0.22f)
        DayKind.PAUSED -> PAUSED_BLUE.copy(alpha = 0.5f)
        DayKind.MISSED -> base
        DayKind.OFF, DayKind.FUTURE, DayKind.BEFORE -> base.copy(alpha = 0.4f)
        DayKind.RELAPSE -> p.bad
        DayKind.CLEAN -> accent.copy(alpha = 0.4f)
    }
}

/** The seven days of this week. Click a day that has come to tick it, or add to it. */
@Composable
private fun Week(card: HabitCard, today: LocalDate, accent: Color, onDay: (LocalDate) -> Unit) {
    val p = LocalPaper.current
    Row(Modifier.fillMaxWidth()) {
        HabitCalendar.weekDays(today).forEach { date ->
            val fill = cellColor(card.rules.cell(date), accent)
            val ink = when {
                fill.alpha < 0.55f -> p.ink2
                fill.luminance() > 0.55f -> Color.Black
                else -> Color.White
            }
            val future = date.isAfter(today)
            Box(
                Modifier
                    .weight(1f)
                    .padding(horizontal = 2.dp)
                    .height(44.dp)
                    .clip(Wobble.Small)
                    .background(fill)
                    .then(if (date == today) Modifier.border(2.dp, p.ink, Wobble.Small) else Modifier)
                    .clickable(enabled = !future) { onDay(date) }
                    .testTag("habit-day-${card.habit.name}-$date"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "${date.dayOfWeek.getDisplayName(DayNameStyle.SHORT, Locale.ENGLISH)} ${date.dayOfMonth}",
                    fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (future) ink.copy(alpha = 0.45f) else ink, maxLines = 1,
                )
            }
        }
    }
}

private val KINDS = listOf(HabitStats.KIND_YES_NO to "Yes or no", HabitStats.KIND_COUNTED to "Count", HabitStats.KIND_RELAPSE to "Avoid")

private val SCHEDULES = listOf(
    HabitPlan.DAILY to "Every day",
    HabitPlan.WEEKDAYS to "Days of the week",
    HabitPlan.WEEKLY to "Times a week",
    HabitPlan.MONTHLY to "Times a month",
    HabitPlan.EVERY_X_DAYS to "Every few days",
)

/** A number as typed; anything that is not one becomes -1, which the phone's own check refuses with its words. */
private fun number(text: String): Double = text.trim().replace(',', '.').toDoubleOrNull() ?: -1.0

/**
 * Add or change a habit. What this form does not show (pauses, checklist steps, difficulty, automatic ticking)
 * stays as the habit had it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HabitFormCard(
    editing: Editing,
    save: (HabitForm, (String?) -> Unit) -> Unit,
    cancel: () -> Unit,
    archive: (HabitEntity) -> Unit,
    delete: (HabitEntity) -> Unit,
) {
    val p = LocalPaper.current
    var form by remember(editing) { mutableStateOf(editing.form) }
    var target by remember(editing) { mutableStateOf(amount(editing.form.target)) }
    var step by remember(editing) { mutableStateOf(amount(editing.form.step)) }
    var times by remember(editing) { mutableStateOf(editing.form.plan.timesPerPeriod.toString()) }
    var every by remember(editing) { mutableStateOf(editing.form.plan.every.toString()) }
    var wrong by remember(editing) { mutableStateOf<String?>(null) }
    var reminder by remember(editing) { mutableStateOf(ReminderDraft()) }

    fun change(next: HabitForm) {
        form = next
        wrong = null
    }

    fun typed(): HabitForm {
        val plan = form.plan
        val scheduled = when (plan.interval) {
            HabitPlan.WEEKLY, HabitPlan.MONTHLY -> plan.copy(timesPerPeriod = times.trim().toIntOrNull() ?: 0)
            // A new "every few days" habit counts from today; an old one keeps its own start.
            HabitPlan.EVERY_X_DAYS -> plan.copy(every = every.trim().toIntOrNull() ?: 0, scheduleStart = plan.scheduleStart ?: LocalDate.now())
            else -> plan
        }
        val counted = form.kind == HabitStats.KIND_COUNTED
        return form.copy(
            target = if (counted) number(target) else form.target,
            step = if (counted) number(step) else form.step,
            plan = scheduled,
        )
    }

    /** Puts the typed reminder on the list. False, with [wrong] said, when it cannot be read. */
    fun addReminder(): Boolean {
        val (made, problem) = reminder.build()
        if (made == null) {
            wrong = problem
            return false
        }
        change(form.copy(reminders = form.reminders.orEmpty() + made))
        reminder = ReminderDraft()
        return true
    }

    PaperCard(Modifier.fillMaxWidth()) {
        Text(if (editing.habit == null) "New habit" else "Change habit", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        Spacer(Modifier.height(10.dp))
        FormRow("Name") { Field(form.name, "habit-name", 280.dp) { change(form.copy(name = it)) } }
        FormRow("Icon") {
            Field(form.icon, "habit-icon", 90.dp) { change(form.copy(icon = it)) }
            HabitEditor.QUICK_ICONS.take(8).forEach { emoji -> PaperPill(emoji, form.icon == emoji, { change(form.copy(icon = emoji)) }) }
        }
        FormRow("Category") { Field(form.category, "habit-category", 200.dp) { change(form.copy(category = it)) } }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            HabitEditor.PALETTE.forEach { colour ->
                Box(
                    Modifier
                        .size(26.dp)
                        .background(Color(colour.toInt()), Wobble.Small)
                        .border(if (form.color == colour) 3.dp else 1.dp, if (form.color == colour) p.ink else p.line, Wobble.Small)
                        .clickable { change(form.copy(color = colour)) }
                        .testTag("habit-colour-$colour"),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        FormRow("Kind") { KINDS.forEach { (id, label) -> PaperPill(label, form.kind == id, { change(form.copy(kind = id)) }, Modifier.testTag("habit-kind-$id")) } }
        if (form.kind == HabitStats.KIND_COUNTED) {
            FormRow("Goal a day") {
                Field(target, "habit-target", 80.dp) { target = it; wrong = null }
                Field(form.unitLabel, "habit-unit", 120.dp) { change(form.copy(unitLabel = it)) }
                Text("each click adds", fontSize = 13.sp, color = p.ink)
                Field(step, "habit-step", 80.dp) { step = it; wrong = null }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SCHEDULES.forEach { (id, label) ->
                PaperPill(label, form.plan.interval == id, { change(form.copy(plan = form.plan.copy(interval = id))) }, Modifier.testTag("habit-schedule-$id"))
            }
        }
        Spacer(Modifier.height(8.dp))
        when (form.plan.interval) {
            HabitPlan.WEEKDAYS -> FormRow("On") {
                HabitEditor.DAY_NAMES.forEachIndexed { i, name ->
                    val day = i + 1
                    val on = day in form.plan.weekdays
                    val days = if (on) form.plan.weekdays - day else (form.plan.weekdays + day).sorted()
                    PaperPill(name, on, { change(form.copy(plan = form.plan.copy(weekdays = days))) }, Modifier.testTag("habit-weekday-$day"))
                }
            }
            HabitPlan.WEEKLY, HabitPlan.MONTHLY -> FormRow("Days") { Field(times, "habit-times", 80.dp) { times = it; wrong = null } }
            HabitPlan.EVERY_X_DAYS -> FormRow("Every") {
                Field(every, "habit-every", 80.dp) { every = it; wrong = null }
                listOf("days", "weeks", "months").forEachIndexed { unit, label ->
                    PaperPill(label, form.plan.unit == unit, { change(form.copy(plan = form.plan.copy(unit = unit))) })
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text("Reminders", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = p.ink)
        Spacer(Modifier.height(6.dp))
        form.reminders.orEmpty().forEach { r ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val words = HabitReminders.describe(r) + if (r.message.isBlank()) "" else " · ${r.message}"
                Text(words, fontSize = 13.sp, color = p.ink, modifier = Modifier.testTag("reminder-${HabitReminders.clock(r.startMinute)}"))
                PaperButton(
                    "Remove", { change(form.copy(reminders = form.reminders.orEmpty() - r)) },
                    Modifier.testTag("reminder-remove-${HabitReminders.clock(r.startMinute)}"), style = PaperButtonStyle.Ghost, small = true,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        FormRow("At") {
            Field(reminder.at, "reminder-at", 90.dp) { reminder = reminder.copy(at = it); wrong = null }
            HabitEditor.DAY_NAMES.forEachIndexed { i, name ->
                val day = i + 1
                val on = day in reminder.days
                PaperPill(name, on, { reminder = reminder.copy(days = if (on) reminder.days - day else (reminder.days + day).sorted()) })
            }
        }
        FormRow("Words") { Field(reminder.message, "reminder-message", 280.dp) { reminder = reminder.copy(message = it) } }
        FormRow("Again every") {
            Field(reminder.everyHours, "reminder-every", 60.dp) { reminder = reminder.copy(everyHours = it); wrong = null }
            Text("hours, until", fontSize = 13.sp, color = p.ink)
            Field(reminder.until, "reminder-until", 90.dp) { reminder = reminder.copy(until = it); wrong = null }
            Text("(leave empty to ring once)", fontSize = 12.sp, color = p.ink2)
        }
        PaperButton("Add reminder", { addReminder() }, Modifier.testTag("reminder-add"), style = PaperButtonStyle.Ghost, small = true)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // A time typed but not yet added is added, not lost.
            PaperButton(
                "Save", { if (reminder.at.isBlank() || addReminder()) save(typed()) { wrong = it } },
                Modifier.testTag("habit-save"), small = true,
            )
            PaperButton("Cancel", cancel, Modifier.testTag("habit-cancel"), style = PaperButtonStyle.Ghost, small = true)
            editing.habit?.let { habit ->
                PaperButton("Archive", { archive(habit) }, Modifier.testTag("habit-archive"), style = PaperButtonStyle.Ghost, small = true)
                PaperButton("Delete", { delete(habit) }, Modifier.testTag("habit-delete"), style = PaperButtonStyle.Danger, small = true)
            }
        }
        wrong?.let { Text(it, fontSize = 13.sp, color = p.bad, modifier = Modifier.testTag("habit-wrong")) }
    }
}

/** A reminder as typed in the form. */
internal data class ReminderDraft(
    val at: String = "",
    val days: List<Int> = HabitReminders.ALL_DAYS,
    val message: String = "",
    val everyHours: String = "",
    val until: String = "",
) {
    /** The reminder, or what is wrong with what was typed. */
    fun build(newId: () -> String = HabitEditor::newId): Pair<HabitReminders.Reminder?, String?> {
        val start = ClockText.parse(at) ?: return null to "Write the reminder's time, such as 8:00 or 21:30."
        val hours = if (everyHours.isBlank()) 0 else everyHours.trim().toIntOrNull()?.takeIf { it > 0 }
            ?: return null to "Repeat every 1 to 23 hours, or leave it empty."
        val last = if (until.isBlank()) null else ClockText.parse(until) ?: return null to "The last time is not a time."
        val made = HabitReminders.Reminder(
            id = newId(), hour = start / 60, minute = start % 60, days = days, message = message.trim(),
            everyHours = hours, untilMinute = if (hours > 0) last else null,
        )
        val problem = HabitReminders.problem(made)
        return if (problem == null) made to null else null to problem
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormRow(label: String, content: @Composable () -> Unit) {
    val p = LocalPaper.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 10.dp)) {
        Text(label, fontSize = 13.sp, color = p.ink, modifier = Modifier.width(90.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
    }
}

@Composable
private fun Field(value: String, tag: String, width: Dp, onChange: (String) -> Unit) {
    val p = LocalPaper.current
    Box(Modifier.width(width).background(p.bg, Wobble.Small).border(1.5.dp, p.pen, Wobble.Small).padding(horizontal = 10.dp, vertical = 8.dp)) {
        BasicTextField(
            value, onChange, singleLine = true, textStyle = TextStyle(color = p.ink, fontSize = 14.sp), cursorBrush = SolidColor(p.ink),
            modifier = Modifier.fillMaxWidth().testTag(tag),
        )
    }
}
