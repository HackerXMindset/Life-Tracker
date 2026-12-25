package com.lifetracker.app.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.data.HabitEditor
import com.lifetracker.app.data.HabitEntity
import com.lifetracker.app.data.HabitForm
import com.lifetracker.app.data.HabitPlan
import com.lifetracker.app.data.HabitReminders
import com.lifetracker.app.data.HabitStats
import com.lifetracker.app.data.HabitStep
import com.lifetracker.app.plan.ClockText
import com.lifetracker.app.ui.IconSets
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperPill
import com.lifetracker.app.ui.theme.Wobble
import java.time.LocalDate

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
 * Add or change a habit. What this form does not show (automatic ticking from the band, pauses) stays as the habit had it;
 * pauses are under More on the card.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HabitFormCard(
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
    var needed by remember(editing) { mutableStateOf(editing.form.stepsNeeded.toString()) }
    var pictures by remember { mutableStateOf<String?>(null) }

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
            stepsNeeded = if (form.anySteps) needed.trim().toIntOrNull() ?: 0 else form.stepsNeeded,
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
        FormRow("Picture") {
            IconSets.icons.forEach { (group, _) ->
                PaperPill(group, pictures == group, { pictures = if (pictures == group) null else group }, Modifier.testTag("habit-pictures-$group"))
            }
        }
        pictures?.let { group ->
            FormRow("") {
                IconSets.icons.firstOrNull { it.first == group }?.second.orEmpty().forEach { name ->
                    val on = form.icon == name
                    Box(
                        Modifier.size(34.dp)
                            .background(if (on) p.surface2 else p.bg, Wobble.Small)
                            .border(if (on) 2.dp else 1.dp, if (on) p.ink else p.line, Wobble.Small)
                            .clickable { change(form.copy(icon = name)) }
                            .testTag("habit-picture-$name"),
                        contentAlignment = Alignment.Center,
                    ) { HabitGlyph(name, name, p.ink, 20.dp) }
                }
            }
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
        if (form.kind == HabitStats.KIND_YES_NO) {
            FormRow("Checklist") {
                PaperButton(
                    "Add a step", { change(form.copy(steps = form.steps + HabitStep(HabitEditor.newId(), ""))) },
                    Modifier.testTag("habit-step-add"), style = PaperButtonStyle.Ghost, small = true,
                )
                if (form.steps.isNotEmpty()) {
                    PaperPill("Any few are enough", form.anySteps, { change(form.copy(anySteps = !form.anySteps)) }, Modifier.testTag("habit-step-any"))
                    if (form.anySteps) Field(needed, "habit-step-needed", 60.dp) { needed = it; wrong = null }
                }
            }
            form.steps.forEachIndexed { i, s ->
                FormRow("Step ${i + 1}") {
                    Field(s.title, "habit-step-title-$i", 280.dp) { title -> change(form.copy(steps = form.steps.map { if (it.id == s.id) it.copy(title = title) else it })) }
                    PaperButton("Remove", { change(form.copy(steps = form.steps.filter { it.id != s.id })) }, style = PaperButtonStyle.Ghost, small = true)
                }
            }
            if (form.steps.all { it.title.isBlank() }) {
                FormRow("Focus") {
                    val on = form.focusOnly == true
                    PaperPill("Only a focus session completes it", on, { change(form.copy(focusOnly = !on)) }, Modifier.testTag("habit-focus-only"))
                }
            }
        }
        FormRow("Difficulty") {
            listOf("Not set", "Easy", "Medium", "Hard").forEachIndexed { level, label ->
                PaperPill(label, form.difficulty == level, { change(form.copy(difficulty = level)) }, Modifier.testTag("habit-difficulty-$level"))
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
internal fun FormRow(label: String, content: @Composable () -> Unit) {
    val p = LocalPaper.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 10.dp)) {
        Text(label, fontSize = 13.sp, color = p.ink, modifier = Modifier.width(90.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
    }
}

@Composable
internal fun Field(value: String, tag: String, width: Dp, onChange: (String) -> Unit) {
    val p = LocalPaper.current
    Box(Modifier.width(width).background(p.bg, Wobble.Small).border(1.5.dp, p.pen, Wobble.Small).padding(horizontal = 10.dp, vertical = 8.dp)) {
        BasicTextField(
            value, onChange, singleLine = true, textStyle = TextStyle(color = p.ink, fontSize = 14.sp), cursorBrush = SolidColor(p.ink),
            modifier = Modifier.fillMaxWidth().testTag(tag),
        )
    }
}
