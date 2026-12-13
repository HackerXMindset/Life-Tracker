package com.lifetracker.app.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.R
import com.lifetracker.app.data.AgentEmbed
import com.lifetracker.app.data.AgentMemory
import com.lifetracker.app.data.MemoryFact
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperDialog
import com.lifetracker.app.ui.theme.PaperField
import com.lifetracker.app.ui.theme.PaperPill
import com.lifetracker.app.ui.theme.Wobble
import java.util.UUID

/** Everything the assistant remembers from your chats: look, pin (so it is always used and never changed by itself), add or delete. */
@Composable
fun AgentMemoryDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val p = LocalPaper.current
    var facts by remember { mutableStateOf(AgentMemory.load(context)) }
    var auto by remember { mutableStateOf(AgentMemory.auto(context)) }
    var meaning by remember { mutableStateOf(AgentMemory.meaning(context)) }
    var note by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }

    fun change(next: (List<MemoryFact>) -> List<MemoryFact>) {
        AgentMemory.update(context, next)
        facts = AgentMemory.load(context)
    }

    PaperDialog(title = "Memory", onDismiss = onDismiss, dismissText = "Close") {
        Text(
            "What the assistant has learned about you from your chats. Each message brings the facts that fit it into the question; pinned facts always go in. " +
                "Everything stays on this phone (only the facts that fit a question are sent to your AI provider along with it).",
            fontSize = 13.sp, color = p.ink2,
        )
        PaperPill(
            if (auto) "Learning from chats: on" else "Learning from chats: off",
            auto, { auto = !auto; AgentMemory.setAuto(context, auto) },
        )
        if (auto) Text("After a message, a quick model checks whether something lasting was said. That is one more AI request for most messages.", fontSize = 12.sp, color = p.ink2)
        PaperPill(
            if (meaning) "Match by meaning: on" else "Match by meaning: off",
            meaning, { meaning = !meaning; AgentMemory.setMeaning(context, meaning) },
        )
        if (meaning) {
            Text(
                if (AgentEmbed.available(context)) "Needs the embedding service of Google or OpenAI: the text of each fact and of your message is sent there to be turned into numbers. Once a day the assistant also tidies repeats and contradictions."
                else "Add a Google (Gemini) or OpenAI key in Settings → AI to use this; until then facts are matched by words.",
                fontSize = 12.sp, color = p.ink2,
            )
        }
        PaperField(value = query, onValueChange = { query = it }, label = "Search", singleLine = true)
        val shown = remember(facts, query) {
            val wanted = AgentMemory.keywords(query)
            facts.filter { wanted.isEmpty() || AgentMemory.score(it, wanted, System.currentTimeMillis()) > 0.0 }
                .sortedWith(compareByDescending<MemoryFact> { it.pinned }.thenByDescending { maxOf(it.updated, it.created) })
        }
        Text("${facts.size} facts" + if (shown.size != facts.size) ", ${shown.size} shown" else "", fontSize = 12.sp, color = p.ink2)
        Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (facts.isEmpty()) Text("Nothing yet. It fills as you talk to the assistant, or add a fact below.", fontSize = 13.sp, color = p.ink2)
            shown.take(60).forEach { f ->
                Row(modifier = Modifier.fillMaxWidth().border(1.dp, p.line, Wobble.Small).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f).padding(vertical = 8.dp)) {
                        Text(f.text, fontSize = 14.sp, color = p.ink)
                        Text(
                            (if (f.source == MemoryFact.USER) "added by you" else "learned from a chat") + (if (f.uses > 0) " · used ${f.uses}×" else ""),
                            fontSize = 11.sp, color = p.ink2,
                        )
                    }
                    Text(
                        if (f.pinned) "📌" else "📍", fontSize = 18.sp,
                        modifier = Modifier.clickable { change { all -> all.map { if (it.id == f.id) it.copy(pinned = !it.pinned) else it } } }.padding(8.dp),
                    )
                    Icon(
                        painterResource(R.drawable.lc_trash), contentDescription = "Forget this", tint = p.ink2,
                        modifier = Modifier.size(40.dp).clickable { change { all -> all.filter { it.id != f.id } } }.padding(10.dp),
                    )
                }
            }
            if (shown.size > 60) Text("Search to see the others.", fontSize = 12.sp, color = p.ink2)
        }
        PaperField(value = note, onValueChange = { note = it }, label = "Add a fact", placeholder = "e.g. Wants protein over 100 g on gym days", singleLine = true)
        PaperButton(
            "Add",
            {
                change { all -> AgentMemory.mine(all, note, System.currentTimeMillis()) { UUID.randomUUID().toString().take(6) } }
                note = ""
            },
            small = true, enabled = note.isNotBlank() && !AgentMemory.looksPrivate(note),
        )
        if (note.isNotBlank() && AgentMemory.looksPrivate(note)) Text("Passwords, codes and long numbers are not kept.", fontSize = 12.sp, color = p.bad)
    }
}
