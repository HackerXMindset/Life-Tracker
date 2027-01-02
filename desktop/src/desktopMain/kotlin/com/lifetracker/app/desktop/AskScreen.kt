package com.lifetracker.app.desktop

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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.ask.AboutStore
import com.lifetracker.app.ask.AskPart
import com.lifetracker.app.ask.Checked
import com.lifetracker.app.ask.Helper
import com.lifetracker.app.ask.Proposed
import com.lifetracker.app.ask.Refs
import com.lifetracker.app.ask.Said
import com.lifetracker.app.ask.Step
import com.lifetracker.app.ask.Undo
import com.lifetracker.app.food.AiAnswer
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperSegmented
import com.lifetracker.app.ui.theme.PaperToggle
import com.lifetracker.app.ui.theme.Wobble
import java.time.LocalDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The records of one question as text, and what the refs in it stand for. */
class Gathered(val text: String, val refs: Refs = Refs())

/** What the Ask page needs from the app: the records as text, who would answer, the asking, and the checking of changes. */
class AskDesk(
    val gather: suspend (Set<AskPart>, Int) -> Gathered,
    val send: suspend (String) -> AiAnswer,
    val company: suspend () -> String?,
    val check: suspend (List<Proposed>, Set<AskPart>, Refs) -> List<Checked> = { _, _, _ -> emptyList() },
    val now: () -> LocalDateTime = LocalDateTime::now,
    val about: AboutStore? = null,
)

enum class ChangeState { Waiting, Saved, Skipped, Undone }

/** One offered change on the page and what became of it. */
class ChangeCard(val step: Step?, val refusal: String? = null) {
    var state by mutableStateOf(ChangeState.Waiting)
    var problem by mutableStateOf<String?>(null)
    var undo: Undo? = null

    /** What the AI is told about this change when you follow up. */
    fun told(): String = when {
        step == null -> "[not offered: ${refusal.orEmpty()}]"
        else -> when (state) {
            ChangeState.Waiting -> "[not saved yet] "
            ChangeState.Saved -> "[saved] "
            ChangeState.Skipped -> "[the person skipped this] "
            ChangeState.Undone -> "[saved, then undone] "
        } + step.summary
    }
}

class Asked(val question: String, val answer: String, val by: String, val parts: Set<AskPart>, val changes: List<ChangeCard>)

/** What is typed, ticked and answered. Kept while the app runs, so looking at another tab loses nothing. Never saved. */
class AskState {
    var question by mutableStateOf("")
    var parts by mutableStateOf(AskPart.entries.filter { it.onAtFirst }.toSet())
    var days by mutableStateOf(7)
    var answers by mutableStateOf(emptyList<Asked>())
    var preview by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    /** Goes up when what is remembered may have changed, so the list is read again. */
    var remembered by mutableStateOf(0)
}

private val RANGES = listOf(7, 30, 90)

/**
 * A question about your own records, answered with your own AI key, which may also offer to add or change something. It sends only
 * when Ask is pressed and saves only when Save is pressed. [scope] outlives the page, so an answer still arrives after looking at another tab.
 */
@Composable
fun AskPage(state: AskState, desk: AskDesk, allowed: List<AskPart>, scope: CoroutineScope, modifier: Modifier = Modifier) {
    val p = LocalPaper.current
    var looked by remember { mutableStateOf(false) }
    var company by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        company = runCatching { desk.company() }.getOrNull()
        looked = true
    }
    val parts = state.parts.filter { it in allowed }.toSet()

    fun start(block: suspend () -> Unit) {
        if (state.busy) return
        state.busy = true
        state.error = null
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state.error = e.message ?: e.javaClass.simpleName
            } finally {
                state.busy = false
            }
        }
    }

    suspend fun save(card: ChangeCard) {
        val step = card.step ?: return
        if (card.state != ChangeState.Waiting) return
        card.problem = null
        try {
            card.undo = step.apply()
            card.state = ChangeState.Saved
            state.remembered++
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            card.problem = e.message ?: e.javaClass.simpleName
        }
    }

    fun ask() {
        val question = state.question.trim()
        val chosen = parts
        val days = state.days
        // Earlier turns go along only if everything they could have used is still ticked.
        val earlier = state.answers.asReversed().filter { chosen.containsAll(it.parts) }
            .map { asked -> Said(asked.question, asked.answer, asked.changes.map { it.told() }) }
        start {
            val records = desk.gather(chosen, days)
            val prompt = Helper.prompt(question, records.text, desk.now(), chosen, earlier, allowed.filter { it !in chosen })
            val answer = desk.send(prompt)
            val reply = Helper.read(answer.text)
            val checked = if (reply.actions.isEmpty()) emptyList() else desk.check(reply.actions, chosen, records.refs)
            var words = reply.text.ifEmpty { if (checked.isEmpty()) "No answer came back. Ask again." else "Here is what I would save." }
            if (reply.more > 0) words += "\nOnly the first ${Helper.MAX_ACTIONS} changes are shown. Ask again for the rest."
            val asked = Asked(question, words, "${answer.provider.company}, ${answer.model}", chosen, checked.map { ChangeCard(it.step, it.refusal) })
            state.answers = listOf(asked) + state.answers
            state.question = ""
        }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PaperCard(Modifier.fillMaxWidth()) {
            Text("What the answer may use", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
            Spacer(Modifier.height(8.dp))
            allowed.forEach { part ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(part.label, fontSize = 14.sp, color = p.ink, modifier = Modifier.weight(1f))
                    PaperToggle(
                        part in state.parts,
                        { on -> state.parts = if (on) state.parts + part else state.parts - part; state.preview = null },
                        Modifier.testTag("ask-part-${part.name}"),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            PaperSegmented(
                RANGES.map { "Last $it days" }, RANGES.indexOf(state.days),
                { state.days = RANGES[it]; state.preview = null },
            )
        }
        PaperCard(Modifier.fillMaxWidth()) {
            Box(
                Modifier.fillMaxWidth().background(p.bg, Wobble.Small).border(1.5.dp, p.pen, Wobble.Small).padding(12.dp),
            ) {
                if (state.question.isEmpty()) Text("How much did I study this week?", fontSize = 14.sp, color = p.ink2)
                BasicTextField(
                    state.question, { state.question = it.take(1_000) }, minLines = 2,
                    textStyle = TextStyle(color = p.ink, fontSize = 14.sp), cursorBrush = SolidColor(p.ink),
                    modifier = Modifier.fillMaxWidth().testTag("ask-box"),
                )
            }
            Spacer(Modifier.height(8.dp))
            val who = company
            Text(
                if (who != null) {
                    "Your question, the ticked records, what is remembered about you and this chat so far are sent to $who with your key (or to another provider you added " +
                        "a key for, if that one is used up). Window and page titles are never sent. Nothing is sent until you press Ask. " +
                        "It can also add to or change what is ticked, but only after you press Save."
                } else if (looked) {
                    "Add an AI key first: on the Food page, choose Describe or photo, then the AI keys."
                } else {
                    ""
                },
                fontSize = 12.sp, color = p.ink2, modifier = Modifier.testTag("ask-note"),
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaperButton(
                    if (state.busy) "Working…" else "Ask",
                    onClick = { ask() },
                    small = true, enabled = who != null && !state.busy && state.question.isNotBlank() && parts.isNotEmpty(),
                    modifier = Modifier.testTag("ask-send"),
                )
                PaperButton(
                    if (state.preview == null) "Show what will be sent" else "Hide it",
                    onClick = {
                        if (state.preview != null) {
                            state.preview = null
                        } else {
                            val chosen = parts
                            val days = state.days
                            start { state.preview = desk.gather(chosen, days).text.ifBlank { "Nothing is recorded for these days." } }
                        }
                    },
                    style = PaperButtonStyle.Ghost, small = true, modifier = Modifier.testTag("ask-preview"),
                )
                if (state.answers.isNotEmpty()) {
                    PaperButton(
                        "Start over", onClick = { state.answers = emptyList() },
                        style = PaperButtonStyle.Ghost, small = true, modifier = Modifier.testTag("ask-clear"),
                    )
                }
            }
            state.error?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, fontSize = 13.sp, color = p.bad, modifier = Modifier.testTag("ask-error"))
            }
            state.preview?.let {
                Spacer(Modifier.height(10.dp))
                SelectionContainer { Text(it, fontSize = 12.sp, color = p.ink2, modifier = Modifier.testTag("ask-records")) }
            }
        }
        desk.about?.let { AboutCard(it, state) }
        state.answers.forEachIndexed { i, asked ->
            PaperCard(Modifier.fillMaxWidth()) {
                Text(asked.question, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = p.ink)
                Spacer(Modifier.height(6.dp))
                SelectionContainer { Text(asked.answer, fontSize = 14.sp, color = p.ink, modifier = Modifier.testTag("ask-answer-$i")) }
                asked.changes.forEachIndexed { n, card ->
                    Spacer(Modifier.height(8.dp))
                    ChangeRow(card, "$i-$n", state.busy, save = { start { save(card) } }, undo = {
                        start {
                            val back = card.undo ?: return@start
                            back()
                            card.state = ChangeState.Undone
                            state.remembered++
                        }
                    })
                }
                // Deletions are never part of "save all": each is pressed on its own.
                val safe = asked.changes.filter { it.step?.destructive == false && it.state == ChangeState.Waiting }
                if (safe.size > 1) {
                    Spacer(Modifier.height(8.dp))
                    PaperButton(
                        "Save all ${safe.size}", onClick = { start { safe.forEach { save(it) } } },
                        small = true, enabled = !state.busy, modifier = Modifier.testTag("ask-save-all-$i"),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text("From ${asked.by}. It can be wrong.", fontSize = 11.sp, color = p.ink2)
            }
        }
    }
}

@Composable
private fun ChangeRow(card: ChangeCard, tag: String, busy: Boolean, save: () -> Unit, undo: () -> Unit) {
    val p = LocalPaper.current
    val step = card.step
    if (step == null) {
        Text("Not offered: ${card.refusal.orEmpty()}", fontSize = 13.sp, color = p.ink2, modifier = Modifier.testTag("ask-refused-$tag"))
        return
    }
    Column(Modifier.fillMaxWidth().border(1.5.dp, if (step.destructive) p.bad else p.pen, Wobble.Small).padding(10.dp)) {
        SelectionContainer { Text(step.summary, fontSize = 14.sp, color = p.ink, modifier = Modifier.testTag("ask-change-$tag")) }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            when (card.state) {
                ChangeState.Waiting -> {
                    PaperButton(
                        if (step.destructive) "Delete" else "Save", onClick = save,
                        style = if (step.destructive) PaperButtonStyle.Danger else PaperButtonStyle.Dark,
                        small = true, enabled = !busy, modifier = Modifier.testTag("ask-save-$tag"),
                    )
                    PaperButton(
                        "Skip", onClick = { card.state = ChangeState.Skipped },
                        style = PaperButtonStyle.Ghost, small = true, enabled = !busy, modifier = Modifier.testTag("ask-skip-$tag"),
                    )
                }
                ChangeState.Saved -> {
                    Text(if (step.destructive) "Deleted." else "Saved.", fontSize = 13.sp, color = p.ink, modifier = Modifier.testTag("ask-done-$tag"))
                    PaperButton("Undo", onClick = undo, style = PaperButtonStyle.Ghost, small = true, enabled = !busy, modifier = Modifier.testTag("ask-undo-$tag"))
                }
                ChangeState.Skipped -> Text("Skipped.", fontSize = 13.sp, color = p.ink2, modifier = Modifier.testTag("ask-done-$tag"))
                ChangeState.Undone -> Text("Undone.", fontSize = 13.sp, color = p.ink2, modifier = Modifier.testTag("ask-done-$tag"))
            }
        }
        card.problem?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, fontSize = 13.sp, color = p.bad, modifier = Modifier.testTag("ask-problem-$tag"))
        }
    }
}

/** Everything remembered about you, each line removable, and a place to add one yourself. */
@Composable
private fun AboutCard(store: AboutStore, state: AskState) {
    val p = LocalPaper.current
    val facts = remember(state.remembered) { store.all() }
    var typed by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    PaperCard(Modifier.fillMaxWidth()) {
        Text("What it remembers about you", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        Spacer(Modifier.height(6.dp))
        if (facts.isEmpty()) Text("Nothing yet. It is sent with every question, so keep only what helps.", fontSize = 13.sp, color = p.ink2)
        facts.forEachIndexed { i, fact ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(fact.text, fontSize = 14.sp, color = p.ink, modifier = Modifier.weight(1f).testTag("ask-fact-$i"))
                PaperButton(
                    "Forget",
                    onClick = {
                        runCatching { store.remove(fact.id) }.onFailure { problem = "Could not save that." }
                        state.remembered++
                    },
                    style = PaperButtonStyle.Ghost, small = true, modifier = Modifier.testTag("ask-forget-$i"),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f).background(p.bg, Wobble.Small).border(1.5.dp, p.pen, Wobble.Small).padding(10.dp)) {
                if (typed.isEmpty()) Text("Such as: my usual tea costs 15", fontSize = 14.sp, color = p.ink2)
                BasicTextField(
                    typed, { typed = it.take(AboutStore.MAX_LENGTH); problem = null }, singleLine = true,
                    textStyle = TextStyle(color = p.ink, fontSize = 14.sp), cursorBrush = SolidColor(p.ink),
                    modifier = Modifier.fillMaxWidth().testTag("ask-fact-box"),
                )
            }
            PaperButton(
                "Remember",
                onClick = {
                    try {
                        store.add(typed)
                        typed = ""
                        problem = null
                        state.remembered++
                    } catch (e: Exception) {
                        problem = e.message ?: "Could not save that."
                    }
                },
                small = true, enabled = typed.isNotBlank(), modifier = Modifier.testTag("ask-remember"),
            )
        }
        problem?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, fontSize = 13.sp, color = p.bad, modifier = Modifier.testTag("ask-fact-problem"))
        }
    }
}
