package com.lifetracker.app.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.data.FocusCredit
import com.lifetracker.app.data.HabitEditor
import com.lifetracker.app.data.HabitNotes
import com.lifetracker.app.data.HabitPauses
import com.lifetracker.app.data.HabitStats
import com.lifetracker.app.data.HabitSteps
import com.lifetracker.app.data.NoteEntity
import com.lifetracker.app.habits.HabitCard
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperPill
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the More part of a card can do. [focus] is null when there is no timer. */
internal class MoreActions(
    val pick: (LocalDate) -> Unit,
    val focus: ((Int, Int) -> Unit)?,
    val pause: (Boolean) -> Unit,
    val pauseFor: (Int) -> Unit,
    val pauseDay: (LocalDate) -> Unit,
    val restDays: (List<Int>) -> Unit,
    val reason: (LocalDate, String?) -> Unit,
    val amount: (LocalDate, Double) -> Unit,
    val clear: (LocalDate) -> Unit,
    val addNote: (LocalDate, String) -> Unit,
    val editNote: (NoteEntity, String) -> Unit,
)

private val DAY = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH)
private const val NOTES_SHOWN = 8

/** The rest of one habit: focusing on it, pausing it, one of its days, and its notes. The phone keeps these on the habit's page. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HabitMore(card: HabitCard, today: LocalDate, day: LocalDate, notes: List<NoteEntity>, actions: MoreActions) {
    val p = LocalPaper.current
    val habit = card.habit
    val tag = habit.name

    @Composable
    fun heading(words: String) {
        Spacer(Modifier.height(6.dp))
        Text(words, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = p.ink)
    }

    @Composable
    fun quiet(words: String) = Text(words, fontSize = 12.sp, color = p.ink2)

    @Composable
    fun flow(content: @Composable () -> Unit) =
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }

    @Composable
    fun button(words: String, id: String, onClick: () -> Unit) =
        PaperButton(words, onClick, Modifier.testTag("$id-$tag"), style = PaperButtonStyle.Ghost, small = true)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val counts = FocusCredit.isTimeHabit(habit) || (habit.kind == HabitStats.KIND_YES_NO && !HabitSteps.isChecklist(habit))
        val focus = actions.focus
        if (focus != null && counts) {
            heading("Focus")
            quiet(if (FocusCredit.isTimeHabit(habit)) "The minutes are added to this habit." else "A finished session ticks this habit.")
            flow {
                val own = FocusCredit.minutesOf(habit)
                (listOf(own, 25, 50, 90).filter { it > 0 }.distinct()).forEach { minutes ->
                    button("$minutes min", "focus-$minutes") { focus(minutes, FocusCredit.breakOf(habit)) }
                }
            }
        }

        heading("Pause")
        val paused = HabitPauses.isPaused(habit.raw)
        quiet(if (paused) "Paused. These days count as neither done nor missed." else "For a holiday or an illness. Nothing recorded is touched.")
        flow {
            button(if (paused) "Resume" else "Pause", "pause") { actions.pause(!paused) }
            if (!paused) {
                listOf(3 to "3 days", 7 to "1 week", 14 to "2 weeks", 30 to "1 month").forEach { (days, label) ->
                    button(label, "pause-$days") { actions.pauseFor(days) }
                }
            }
        }
        heading("Rest days (never count)")
        val rest = HabitPauses.restDays(habit.raw)
        flow {
            HabitEditor.DAY_NAMES.forEachIndexed { i, label ->
                val weekday = i + 1
                PaperPill(label, weekday in rest, { actions.restDays(if (weekday in rest) rest - weekday else rest + weekday) }, Modifier.testTag("rest-$weekday-$tag"))
            }
        }

        heading("One day")
        flow {
            button("‹", "day-back") { actions.pick(day.minusDays(1)) }
            Text(day.format(DAY), fontSize = 13.sp, color = p.ink, modifier = Modifier.testTag("day-picked-$tag"))
            if (day.isBefore(today)) button("›", "day-next") { actions.pick(day.plusDays(1)) }
        }
        quiet("Or right-click a day above.")
        val inPause = HabitPauses.isInPause(habit.raw, day, today)
        flow {
            if (HabitPauses.isRestDay(habit.raw, day) && !inPause) {
                quiet("A rest day of the week.")
            } else {
                button(if (inPause) "Resume this day" else "Pause this day", "day-pause") { actions.pauseDay(day) }
            }
            button("Clear this day", "day-clear") { actions.clear(day) }
        }
        if (habit.kind == HabitStats.KIND_COUNTED) {
            key(day) {
                var typed by remember { mutableStateOf("") }
                flow {
                    quiet("Total for the day")
                    Field(typed, "day-amount-$tag", 80.dp) { typed = it }
                    button("Set", "day-amount-set") {
                        typed.trim().replace(',', '.').toDoubleOrNull()?.let { actions.amount(day, it); typed = "" }
                    }
                }
            }
        }
        if (card.rules.canMiss(day) && habit.kind != HabitStats.KIND_RELAPSE && !card.rules.tracking) {
            val reason = HabitEditor.missReasons(habit.raw)[day].orEmpty()
            quiet(if (reason.isEmpty()) "Why was it missed?" else "Missed: $reason")
            flow {
                HabitEditor.reasonOptions(habit).forEach { option ->
                    PaperPill(option, reason == option, { actions.reason(day, if (reason == option) null else option) }, Modifier.testTag("reason-$option-$tag"))
                }
            }
            key(day) {
                var typed by remember { mutableStateOf("") }
                flow {
                    Field(typed, "reason-own-$tag", 220.dp) { typed = it }
                    button("Save reason", "reason-save") { if (typed.isNotBlank()) { actions.reason(day, typed); typed = "" } }
                }
            }
        }

        heading("Notes")
        var text by remember { mutableStateOf("") }
        // The note being changed, or null while writing a new one.
        var changing by remember { mutableStateOf<NoteEntity?>(null) }
        flow {
            Field(text, "note-text-$tag", 360.dp) { text = it }
            button(if (changing == null) "Add note" else "Save note", "note-save") {
                if (text.isNotBlank()) {
                    val old = changing
                    if (old == null) actions.addNote(day, text) else actions.editNote(old, text)
                    text = ""
                    changing = null
                }
            }
            if (changing != null) button("Cancel", "note-cancel") { text = ""; changing = null }
        }
        if (changing == null) quiet("A new note goes on ${HabitNotes.dayLabel(day.toString(), today)}.")
        notes.take(NOTES_SHOWN).forEach { note ->
            flow {
                quiet(HabitNotes.dayLabel(note.date, today))
                Text(note.text, fontSize = 13.sp, color = p.ink, modifier = Modifier.testTag("note-$tag"))
                button("Change", "note-change") { changing = note; text = note.text }
            }
        }
        if (notes.size > NOTES_SHOWN) quiet("${notes.size - NOTES_SHOWN} older notes are not shown here.")
    }
}
