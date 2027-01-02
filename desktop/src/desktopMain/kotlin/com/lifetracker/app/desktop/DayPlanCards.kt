package com.lifetracker.app.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.data.EntryEntity
import com.lifetracker.app.data.TodoEntity
import com.lifetracker.app.plan.Activities
import com.lifetracker.app.plan.ClockText
import com.lifetracker.app.plan.DayPlan
import com.lifetracker.app.plan.EntryDraft
import com.lifetracker.app.plan.PlannedDay
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperPill
import com.lifetracker.app.ui.theme.Wobble
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The log, to-dos and notes the Timeline shows under a day. Null (as in most tests) leaves them out. */
val LocalDayPlan = staticCompositionLocalOf<DayPlan?> { null }

/** The last thing deleted, with its way back. */
private class Undo(val words: String, val run: suspend () -> Unit)

/** What the person writes about [date]: the log, to-dos and notes. */
@Composable
fun DayPlanSection(plan: DayPlan, date: LocalDate, today: LocalDate) {
    val p = LocalPaper.current
    val scope = rememberCoroutineScope()
    var failed by remember(date) { mutableStateOf<String?>(null) }
    var undo by remember(date) { mutableStateOf<Undo?>(null) }

    fun act(work: suspend () -> Unit) {
        scope.launch {
            failed = try {
                work()
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                "Could not save: ${e.message ?: e.javaClass.simpleName}."
            }
        }
    }

    val flow = remember(plan, date, today) { plan.watch(date) }
    val latest by flow.collectAsState(null)
    val day = latest?.takeIf { it.date == date } ?: return

    failed?.let { Text(it, fontSize = 13.sp, color = p.bad, modifier = Modifier.testTag("plan-failed")) }
    undo?.let { u ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(u.words, fontSize = 13.sp, color = p.ink, modifier = Modifier.testTag("plan-deleted"))
            PaperButton("Undo", { undo = null; act(u.run) }, Modifier.testTag("plan-undo"), style = PaperButtonStyle.Ghost, small = true)
        }
    }

    LogCard(plan, day, ::act) { e ->
        act {
            plan.removeEntry(e)
            undo = Undo("Deleted \"${e.title}\".") { plan.restoreEntry(e) }
        }
    }
    TodoCard(plan, day, today, ::act) { t ->
        act {
            plan.removeTodo(t)
            undo = Undo("Deleted \"${t.text}\".") { plan.restoreTodo(t) }
        }
    }
    NotesCard(plan, day, ::act) { words, back ->
        undo = Undo(words, back)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LogCard(plan: DayPlan, day: PlannedDay, act: (suspend () -> Unit) -> Unit, onDelete: (EntryEntity) -> Unit) {
    val p = LocalPaper.current
    var draft by remember(day.date) { mutableStateOf(EntryDraft()) }
    var editing by remember(day.date) { mutableStateOf<EntryEntity?>(null) }
    var wrong by remember(day.date) { mutableStateOf<String?>(null) }

    fun set(next: EntryDraft) {
        draft = next
        wrong = null
    }

    PaperCard(Modifier.fillMaxWidth()) {
        Text("Your log", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        Text("What you did, on the computer or away from it.", fontSize = 12.sp, color = p.ink2)
        Spacer(Modifier.height(8.dp))
        day.entries.forEach { e ->
            fun change() {
                editing = e
                set(EntryDraft(ClockText.format(e.startMinute), e.endMinute?.let(ClockText::format).orEmpty(), e.category, e.title, e.note))
            }
            fun remove() {
                if (editing?.id == e.id) {
                    editing = null
                    set(EntryDraft())
                }
                onDelete(e)
            }
            RightClickMenu({
                listOf(MenuChoice("Edit this entry", ::change), MenuChoice("Delete this entry", ::remove))
            }) {
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.width(10.dp).height(10.dp).background(Color(Activities.byId(e.category, day.activities).argb)))
                    Column(Modifier.weight(1f)) {
                        val time = ClockText.format(e.startMinute) + (e.endMinute?.let { " to ${ClockText.format(it)}" } ?: "")
                        Text("$time  ${e.title}", fontSize = 13.sp, color = p.ink, modifier = Modifier.testTag("entry-${e.title}"))
                        val under = listOf(Activities.byId(e.category, day.activities).name, e.note).filter { it.isNotEmpty() }.joinToString(" · ")
                        Text(under, fontSize = 11.sp, color = p.ink2)
                    }
                    PaperButton("Edit", ::change, Modifier.testTag("entry-edit-${e.title}"), style = PaperButtonStyle.Ghost, small = true)
                    PaperButton("Delete", ::remove, Modifier.testTag("entry-delete-${e.title}"), style = PaperButtonStyle.Ghost, small = true)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("From", fontSize = 13.sp, color = p.ink)
            PlanField(draft.from, "entry-from", 90.dp) { set(draft.copy(from = it)) }
            Text("to", fontSize = 13.sp, color = p.ink)
            PlanField(draft.to, "entry-to", 90.dp) { set(draft.copy(to = it)) }
            Text("Leave \"to\" empty for a single moment.", fontSize = 12.sp, color = p.ink2)
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // An archived activity is offered only to the entry that already has it.
            day.activities.filter { !it.archived || it.id == draft.category }.forEach { a ->
                PaperPill(a.name, draft.category == a.id, { set(draft.copy(category = a.id)) }, Modifier.testTag("entry-activity-${a.id}"), dot = Color(a.argb))
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Name", fontSize = 13.sp, color = p.ink)
            PlanField(draft.title, "entry-title", 220.dp) { set(draft.copy(title = it)) }
            Text("Note", fontSize = 13.sp, color = p.ink)
            PlanField(draft.note, "entry-note", 220.dp) { set(draft.copy(note = it)) }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperButton(
                if (editing == null) "Add to log" else "Save",
                {
                    val typed = draft
                    val old = editing
                    act {
                        val problem = plan.saveEntry(day.date, typed, old)
                        wrong = problem
                        if (problem == null) {
                            draft = EntryDraft()
                            editing = null
                        }
                    }
                },
                Modifier.testTag("entry-save"), small = true,
            )
            if (editing != null) {
                PaperButton("Cancel", { editing = null; set(EntryDraft()) }, Modifier.testTag("entry-cancel"), style = PaperButtonStyle.Ghost, small = true)
            }
        }
        wrong?.let { Text(it, fontSize = 13.sp, color = p.bad, modifier = Modifier.testTag("entry-wrong")) }
    }
}

@Composable
private fun TodoCard(plan: DayPlan, day: PlannedDay, today: LocalDate, act: (suspend () -> Unit) -> Unit, onDelete: (TodoEntity) -> Unit) {
    val p = LocalPaper.current
    var text by remember(day.date) { mutableStateOf("") }
    var at by remember(day.date) { mutableStateOf("") }
    var wrong by remember(day.date) { mutableStateOf<String?>(null) }

    fun add(on: LocalDate) {
        val typed = text
        val time = at
        act {
            val problem = plan.addTodo(on, typed, time)
            wrong = problem
            if (problem == null) {
                text = ""
                at = ""
            }
        }
    }

    PaperCard(Modifier.fillMaxWidth()) {
        Text("To-dos", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        Spacer(Modifier.height(8.dp))
        day.todos.forEach { t -> TodoRow(t, null, { act { plan.tick(t) } }, onDelete = { onDelete(t) }) }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlanField(text, "todo-text", 280.dp) { text = it; wrong = null }
            Text("at", fontSize = 13.sp, color = p.ink)
            PlanField(at, "todo-at", 90.dp) { at = it; wrong = null }
            PaperButton("Add", { add(day.date) }, Modifier.testTag("todo-add"), small = true)
            if (day.date == today) {
                PaperButton("Add for tomorrow", { add(today.plusDays(1)) }, Modifier.testTag("todo-add-tomorrow"), style = PaperButtonStyle.Ghost, small = true)
            }
        }
        wrong?.let { Text(it, fontSize = 13.sp, color = p.bad, modifier = Modifier.testTag("todo-wrong")) }
        if (day.leftOver.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text("Still open from earlier", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = p.ink)
            day.leftOver.forEach { t ->
                TodoRow(t, t.date, { act { plan.tick(t) } }, move = { act { plan.moveTodo(t, today) } }, onDelete = { onDelete(t) })
            }
        }
        if (day.comingUp.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text("Coming up", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = p.ink)
            day.comingUp.forEach { t ->
                TodoRow(t, t.date, { act { plan.tick(t) } }, move = { act { plan.moveTodo(t, today) } }, onDelete = { onDelete(t) })
            }
        }
    }
}

@Composable
private fun TodoRow(todo: TodoEntity, on: String?, tick: () -> Unit, move: (() -> Unit)? = null, onDelete: () -> Unit) {
    val p = LocalPaper.current
    RightClickMenu({
        listOfNotNull(
            MenuChoice(if (todo.done) "Mark as not done" else "Mark as done", tick),
            move?.let { MenuChoice("Move it to today", it) },
            MenuChoice("Delete this to-do", onDelete),
        )
    }) {
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperButton(
                if (todo.done) "✓" else "○", tick, Modifier.testTag("todo-tick-${todo.text}"),
                style = if (todo.done) PaperButtonStyle.Dark else PaperButtonStyle.Ghost, small = true,
            )
            val words = listOfNotNull(on, todo.minutes?.let(ClockText::format), todo.text).joinToString("  ")
            Text(
                words, fontSize = 13.sp, color = if (todo.done) p.ink2 else p.ink,
                textDecoration = if (todo.done) TextDecoration.LineThrough else null,
                modifier = Modifier.weight(1f).testTag("todo-${todo.text}"),
            )
            if (move != null) PaperButton("Move to today", move, Modifier.testTag("todo-move-${todo.text}"), style = PaperButtonStyle.Ghost, small = true)
            PaperButton("Delete", onDelete, Modifier.testTag("todo-delete-${todo.text}"), style = PaperButtonStyle.Ghost, small = true)
        }
    }
}

@Composable
private fun NotesCard(plan: DayPlan, day: PlannedDay, act: (suspend () -> Unit) -> Unit, deleted: (String, suspend () -> Unit) -> Unit) {
    val p = LocalPaper.current
    var text by remember(day.date) { mutableStateOf("") }
    PaperCard(Modifier.fillMaxWidth()) {
        Text("Notes", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        Spacer(Modifier.height(8.dp))
        day.notes.forEach { n ->
            fun remove() = act {
                plan.removeNote(n)
                deleted("Deleted a note.") { plan.restoreNote(n) }
            }
            RightClickMenu({
                listOf(MenuChoice("Delete this note") { remove() })
            }) {
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(n.text, fontSize = 13.sp, color = p.ink, modifier = Modifier.weight(1f).testTag("note-${n.id}"))
                    PaperButton("Delete", { remove() }, Modifier.testTag("note-delete-${n.id}"), style = PaperButtonStyle.Ghost, small = true)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlanField(text, "note-text", 420.dp) { text = it }
            PaperButton(
                "Add note",
                {
                    val typed = text
                    act { if (plan.addNote(day.date, typed)) text = "" }
                },
                Modifier.testTag("note-add"), small = true,
            )
        }
    }
}

@Composable
private fun PlanField(value: String, tag: String, width: Dp, onChange: (String) -> Unit) {
    val p = LocalPaper.current
    Box(Modifier.width(width).background(p.bg, Wobble.Small).border(1.5.dp, p.pen, Wobble.Small).padding(horizontal = 10.dp, vertical = 8.dp)) {
        BasicTextField(
            value, onChange, singleLine = true, textStyle = TextStyle(color = p.ink, fontSize = 14.sp), cursorBrush = SolidColor(p.ink),
            modifier = Modifier.fillMaxWidth().testTag(tag),
        )
    }
}
