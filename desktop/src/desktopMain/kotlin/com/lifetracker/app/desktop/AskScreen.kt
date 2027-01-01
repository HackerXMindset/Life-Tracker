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
import com.lifetracker.app.ask.AskPart
import com.lifetracker.app.food.AiAnswer
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperSegmented
import com.lifetracker.app.ui.theme.PaperToggle
import com.lifetracker.app.ui.theme.Wobble
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What the Ask page needs from the app: the records as text, who would answer, and the asking itself. */
class AskDesk(
    val gather: suspend (Set<AskPart>, Int) -> String,
    val send: suspend (String) -> AiAnswer,
    val company: suspend () -> String?,
    val today: () -> LocalDate = LocalDate::now,
)

class Asked(val question: String, val answer: String, val by: String)

/** What is typed, ticked and answered. Kept while the app runs, so looking at another tab loses nothing. Never saved. */
class AskState {
    var question by mutableStateOf("")
    var parts by mutableStateOf(AskPart.entries.filter { it.onAtFirst }.toSet())
    var days by mutableStateOf(7)
    var answers by mutableStateOf(emptyList<Asked>())
    var preview by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
}

private val RANGES = listOf(7, 30, 90)

/**
 * A question about your own records, answered with your own AI key. It reads only, and sends only when Ask is pressed.
 * [scope] outlives the page, so an answer still arrives after looking at another tab.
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
                    "Your question and the ticked records are sent to $who with your key (or to another provider you added a key for, if " +
                        "that one is used up). Window and page titles are never sent. Nothing is sent until you press Ask."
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
                    onClick = {
                        val question = state.question.trim()
                        val chosen = parts
                        val days = state.days
                        start {
                            val records = desk.gather(chosen, days)
                            val answer = desk.send(com.lifetracker.app.ask.AskData.prompt(question, records, desk.today()))
                            state.answers = listOf(Asked(question, answer.text, "${answer.provider.company}, ${answer.model}")) + state.answers
                            state.question = ""
                        }
                    },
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
                            start { state.preview = desk.gather(chosen, days).ifBlank { "Nothing is recorded for these days." } }
                        }
                    },
                    style = PaperButtonStyle.Ghost, small = true, modifier = Modifier.testTag("ask-preview"),
                )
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
        state.answers.forEachIndexed { i, asked ->
            PaperCard(Modifier.fillMaxWidth()) {
                Text(asked.question, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = p.ink)
                Spacer(Modifier.height(6.dp))
                SelectionContainer { Text(asked.answer, fontSize = 14.sp, color = p.ink, modifier = Modifier.testTag("ask-answer-$i")) }
                Spacer(Modifier.height(6.dp))
                Text("From ${asked.by}. It can be wrong; each question is answered on its own.", fontSize = 11.sp, color = p.ink2)
            }
        }
    }
}
