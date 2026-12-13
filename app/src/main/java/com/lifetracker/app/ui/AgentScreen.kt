package com.lifetracker.app.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lifetracker.app.R
import com.lifetracker.app.data.AgentFormat
import com.lifetracker.app.data.AgentAbout
import com.lifetracker.app.data.AgentAction
import com.lifetracker.app.data.AgentArea
import com.lifetracker.app.data.AgentNudgeScheduler
import com.lifetracker.app.data.AgentNudgeSettings
import com.lifetracker.app.data.AgentVisibility
import com.lifetracker.app.data.AgentException
import com.lifetracker.app.data.ChatMessage
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperDialog
import com.lifetracker.app.ui.theme.PaperField
import com.lifetracker.app.ui.theme.PaperToggle
import com.lifetracker.app.ui.theme.Wobble
import java.io.File

/** The AI tab: tell it what you did or ask it something; it proposes what to log or change and does it when you confirm. */
@Composable
fun AgentScreen(vm: AgentViewModel = viewModel()) {
    val p = LocalPaper.current
    val context = LocalContext.current
    val messages by vm.messages.collectAsState()
    val busy by vm.busy.collectAsState()
    val liveSteps by vm.liveSteps.collectAsState()
    var draft by rememberSaveable { mutableStateOf("") }
    var photo by remember { mutableStateOf<Uri?>(null) }
    var askClear by remember { mutableStateOf(false) }
    var showChats by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var showMemory by remember { mutableStateOf(false) }
    var showSee by remember { mutableStateOf(false) }
    var showNudges by remember { mutableStateOf(false) }
    var deleteChatId by remember { mutableStateOf<String?>(null) }
    val chats by vm.chats.collectAsState()
    val openId by vm.currentId.collectAsState()
    val listState = rememberLazyListState()
    val chatRequest by com.lifetracker.app.data.AgentNav.chatRequests.collectAsState()
    LaunchedEffect(chatRequest) {
        chatRequest?.let { vm.showChat(it); com.lifetracker.app.data.AgentNav.consumeChat() }
    }

    fun cameraUri(): Uri {
        val dir = File(context.cacheDir, "food-photos").apply { mkdirs() }
        return FileProvider.getUriForFile(context, context.packageName + ".photos", File(dir, "agent.jpg"))
    }

    val take = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) photo = cameraUri() }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) photo = uri }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val heard = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!heard.isNullOrBlank()) draft = if (draft.isBlank()) heard else draft.trimEnd() + " " + heard
    }
    var photoMenu by remember { mutableStateOf(false) }

    LaunchedEffect(messages.size, busy) {
        val last = messages.size + (if (busy) 1 else 0) - 1
        if (last >= 0) listState.animateScrollToItem(last)
    }

    fun send() {
        if (busy || (draft.isBlank() && photo == null)) return
        vm.send(draft, photo)
        draft = ""
        photo = null
    }

    Column(modifier = Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp)) {
        Row(modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f).clickable { showChats = true }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        chats.firstOrNull { it.id == openId }?.title?.takeIf { it != "New chat" } ?: "Assistant",
                        fontSize = 19.sp, fontWeight = FontWeight.Bold, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Icon(painterResource(R.drawable.lc_chevron_down), contentDescription = "Your chats", tint = p.ink2, modifier = Modifier.padding(start = 4.dp).size(22.dp))
                }
                if (messages.isEmpty()) Text("Tell me what you did. I will ask before changing anything.", fontSize = 12.sp, color = p.ink2)
            }
            if (messages.isNotEmpty()) {
                Icon(
                    painterResource(R.drawable.lc_plus), contentDescription = "New chat", tint = p.ink,
                    modifier = Modifier.size(40.dp).clickable { vm.newChat() }.padding(9.dp),
                )
                Icon(
                    painterResource(R.drawable.lc_trash), contentDescription = "Clear this chat", tint = p.ink2,
                    modifier = Modifier.size(40.dp).clickable { askClear = true }.padding(9.dp),
                )
            }
        }

        if (vm.needsKey()) {
            Text(
                "Add your AI key first (Settings → AI). The assistant uses the same key as the food reader.",
                fontSize = 13.sp, color = p.bad, modifier = Modifier.padding(bottom = 8.dp),
            )
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (messages.isEmpty() && !busy) {
                Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                    Text("Try saying", fontSize = 12.sp, color = p.ink2, modifier = Modifier.padding(bottom = 8.dp))
                    listOf(
                        "I drank 2 glasses of water",
                        "Spent 200 on tea and snacks",
                        "How much did I spend this month?",
                        "Add a habit: read 20 pages a day",
                    ).forEach { sample ->
                        Text(
                            sample, fontSize = 14.sp, color = p.ink,
                            modifier = Modifier
                                .padding(bottom = 8.dp)
                                .border(1.dp, p.line, Wobble.Small)
                                .background(p.surface, Wobble.Small)
                                .clickable { draft = sample }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
            } else {
                LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
                    items(messages, key = { it.id }) { m -> MessageItem(m, vm) }
                    if (busy) item(key = "typing") { Working(liveSteps) }
                }
            }
        }

        if (photo != null) {
            Row(
                modifier = Modifier.padding(top = 6.dp).border(1.dp, p.line, Wobble.Small).background(p.surface, Wobble.Small).padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Photo attached", fontSize = 13.sp, color = p.ink)
                Icon(
                    painterResource(R.drawable.lc_x), contentDescription = "Remove the photo", tint = p.ink2,
                    modifier = Modifier.padding(start = 8.dp).size(28.dp).clickable { photo = null }.padding(6.dp),
                )
            }
        }

        Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.Bottom) {
            Box {
                Icon(
                    painterResource(R.drawable.lc_image_plus), contentDescription = "Attach a photo", tint = p.ink,
                    modifier = Modifier.size(44.dp).clickable { photoMenu = true }.padding(10.dp),
                )
                androidx.compose.material3.DropdownMenu(expanded = photoMenu, onDismissRequest = { photoMenu = false }) {
                    androidx.compose.material3.DropdownMenuItem(text = { Text("Camera") }, onClick = { photoMenu = false; take.launch(cameraUri()) })
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text("Gallery") },
                        onClick = { photoMenu = false; pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    )
                }
            }
            Icon(
                painterResource(R.drawable.lc_mic), contentDescription = "Speak", tint = p.ink,
                modifier = Modifier.size(44.dp).clickable {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_PROMPT, "Tell me what you did")
                    try {
                        speech.launch(intent)
                    } catch (e: ActivityNotFoundException) {
                        Toast.makeText(context, "Voice typing is not available on this phone. Type it instead.", Toast.LENGTH_LONG).show()
                    }
                }.padding(10.dp),
            )
            PaperField(
                value = draft, onValueChange = { draft = it }, label = "", placeholder = "Message", modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions.Default,
            )
            Box(
                modifier = Modifier.padding(start = 6.dp).size(44.dp)
                    .background(if (busy || (draft.isBlank() && photo == null)) p.line else p.ink, Wobble.Small)
                    .clickable { send() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.lc_arrow_up), contentDescription = "Send", tint = p.bg, modifier = Modifier.size(22.dp))
            }
        }
    }

    if (askClear) {
        PaperDialog(
            title = "Clear this chat?",
            onDismiss = { askClear = false },
            confirmText = "Clear",
            onConfirm = { vm.clear(); askClear = false },
            confirmStyle = PaperButtonStyle.Danger,
        ) {
            Text("This empties this chat. What it already logged stays.", color = p.ink2)
        }
    }

    if (showChats) {
        PaperDialog(
            title = "Your chats",
            onDismiss = { showChats = false },
            confirmText = "New chat",
            onConfirm = { vm.newChat(); showChats = false },
            dismissText = "Close",
        ) {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                chats.forEach { c ->
                    val mine = c.id == openId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(if (mine) 2.dp else 1.dp, if (mine) p.pen else p.line, Wobble.Small)
                            .clickable { vm.openChat(c.id); showChats = false }
                            .padding(start = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(vertical = 8.dp)) {
                            Text(c.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink, maxLines = 1)
                            Text(
                                java.time.Instant.ofEpochMilli(c.updated).atZone(java.time.ZoneId.systemDefault())
                                    .format(java.time.format.DateTimeFormatter.ofPattern("d MMM, HH:mm")),
                                fontSize = 12.sp, color = p.ink2,
                            )
                        }
                        Icon(
                            painterResource(R.drawable.lc_trash), contentDescription = "Delete this chat", tint = p.ink2,
                            modifier = Modifier.size(40.dp).clickable { deleteChatId = c.id }.padding(10.dp),
                        )
                    }
                }
                PaperButton("About you", { showChats = false; showAbout = true }, style = PaperButtonStyle.Ghost, small = true)
                PaperButton("Memory", { showChats = false; showMemory = true }, style = PaperButtonStyle.Ghost, small = true)
                PaperButton("What it can see", { showChats = false; showSee = true }, style = PaperButtonStyle.Ghost, small = true)
                PaperButton("Nudges", { showChats = false; showNudges = true }, style = PaperButtonStyle.Ghost, small = true)
            }
        }
    }

    if (showSee) {
        val on = remember { mutableStateOf(AgentArea.values().associateWith { AgentVisibility.isOn(context, it) }) }
        PaperDialog(title = "What it can see", onDismiss = { showSee = false }, dismissText = "Close") {
            Text(
                "Each message sends the text of the areas below to your AI provider (Google or OpenRouter) with your key, so it can answer. " +
                    "An area that is off is left out and the assistant cannot change it. Photos are sent only when you attach one.",
                fontSize = 13.sp, color = p.ink2,
            )
            AgentArea.values().forEach { area ->
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(area.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                        Text(area.hint, fontSize = 12.sp, color = p.ink2)
                    }
                    PaperToggle(on.value.getValue(area), { v ->
                        AgentVisibility.set(context, area, v)
                        on.value = on.value + (area to v)
                    })
                }
            }
        }
    }

    if (showNudges) {
        var recap by remember { mutableStateOf(AgentNudgeSettings.recap(context)) }
        var budget by remember { mutableStateOf(AgentNudgeSettings.budget(context)) }
        var checkins by remember { mutableStateOf(com.lifetracker.app.data.AgentProactiveSettings.checkins(context)) }
        var autopilot by remember { mutableStateOf(com.lifetracker.app.data.AgentAutopilot.on(context)) }
        var tasks by remember { mutableStateOf(com.lifetracker.app.data.AgentProactiveSettings.tasks(context)) }
        PaperDialog(title = "Nudges", onDismiss = { showNudges = false }, dismissText = "Close") {
            Text(
                "The recap and budget warning come once a day at 9 pm. The recap asks the AI only on a day when you logged something, and only reads the areas it may see. " +
                    "For water, use the water reminders in Food settings.",
                fontSize = 13.sp, color = p.ink2,
            )
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Daily recap", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                    Text("Two sentences about your day", fontSize = 12.sp, color = p.ink2)
                }
                PaperToggle(recap, { recap = it; AgentNudgeSettings.setRecap(context, it); AgentNudgeScheduler.rearmAll(context) })
            }
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Budget warning", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                    Text("When a budget passes 80% or 100%", fontSize = 12.sp, color = p.ink2)
                }
                PaperToggle(budget, { budget = it; AgentNudgeSettings.setBudget(context, it); AgentNudgeScheduler.rearmAll(context) })
            }
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Check-ins", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                    Text("At 11:00, 15:00 and 19:00, only when something is off (habits left, no food logged, little water, high spending). Free, no AI. Three a day at most; they land in the chat \"Check-ins and tasks\".", fontSize = 12.sp, color = p.ink2)
                }
                PaperToggle(checkins, { checkins = it; com.lifetracker.app.data.AgentProactiveSettings.setCheckins(context, it); AgentNudgeScheduler.rearmAll(context) })
            }
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Autopilot", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                    Text("On: the assistant runs steps that delete nothing without asking, and keeps going until the job is done (up to 8 steps). Every step stays visible and can be undone. Anything that deletes still waits for your yes. Off: it asks before every action.", fontSize = 12.sp, color = p.ink2)
                }
                PaperToggle(autopilot, { autopilot = it; com.lifetracker.app.data.AgentAutopilot.set(context, it) })
            }
            Text("Scheduled tasks", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
            Text(
                "Ask in the chat: \"every morning at 8 tell me my plan\". Each run asks the AI with your key. Changes it proposes wait for your OK.",
                fontSize = 12.sp, color = p.ink2,
            )
            if (tasks.isEmpty()) Text("No scheduled tasks.", fontSize = 13.sp, color = p.ink2)
            tasks.forEach { t ->
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(com.lifetracker.app.data.AgentTaskRules.line(t), fontSize = 13.sp, color = p.ink, modifier = Modifier.weight(1f))
                    PaperButton("Delete", {
                        com.lifetracker.app.data.AgentProactiveSettings.setTasks(context, tasks.filter { it.id != t.id })
                        tasks = com.lifetracker.app.data.AgentProactiveSettings.tasks(context)
                        AgentNudgeScheduler.rearmAll(context)
                    }, style = PaperButtonStyle.Ghost, small = true)
                }
            }
        }
    }

    if (showMemory) AgentMemoryDialog(onDismiss = { showMemory = false })

    if (showAbout) {
        var facts by remember { mutableStateOf(AgentAbout.list(context)) }
        var note by remember { mutableStateOf("") }
        PaperDialog(title = "About you", onDismiss = { showAbout = false }, dismissText = "Close") {
            Text(
                "Short notes the assistant reads every time: nicknames, usual meals, units. It can also suggest notes; you confirm each one.",
                fontSize = 13.sp, color = p.ink2,
            )
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (facts.isEmpty()) Text("No notes yet.", fontSize = 13.sp, color = p.ink2)
                facts.forEach { f ->
                    Row(modifier = Modifier.fillMaxWidth().border(1.dp, p.line, Wobble.Small).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(f, fontSize = 14.sp, color = p.ink, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
                        Icon(
                            painterResource(R.drawable.lc_trash), contentDescription = "Remove this note", tint = p.ink2,
                            modifier = Modifier.size(40.dp).clickable {
                                facts = AgentAbout.without(facts, f).first
                                AgentAbout.save(context, facts)
                            }.padding(10.dp),
                        )
                    }
                }
            }
            PaperField(value = note, onValueChange = { note = it }, label = "New note", placeholder = "e.g. Haris bhai sends me pocket money", singleLine = true)
            PaperButton(
                "Add note",
                {
                    try {
                        facts = AgentAbout.with(facts, note)
                        AgentAbout.save(context, facts)
                        note = ""
                    } catch (e: AgentException) {
                        Toast.makeText(context, e.message, Toast.LENGTH_SHORT).show()
                    }
                },
                small = true, enabled = note.isNotBlank(),
            )
        }
    }

    deleteChatId?.let { id ->
        PaperDialog(
            title = "Delete this chat?",
            onDismiss = { deleteChatId = null },
            confirmText = "Delete",
            onConfirm = { vm.deleteChat(id); deleteChatId = null },
            confirmStyle = PaperButtonStyle.Danger,
        ) {
            Text("The conversation is removed. What it already logged stays.", color = p.ink2)
        }
    }
}

@Composable
private fun Bubble(text: String, fromUser: Boolean, error: Boolean, photo: Boolean = false) {
    val p = LocalPaper.current
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = if (fromUser) Arrangement.End else Arrangement.Start) {
        val shape = Wobble.Card
        Column(
            modifier = Modifier
                .widthIn(max = 310.dp)
                .then(
                    if (fromUser) Modifier.background(p.ink, shape)
                    else Modifier.background(p.surface, shape).border(BorderStroke(1.dp, if (error) p.bad else p.line), shape),
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            if (photo) Text("📷 Photo", fontSize = 12.sp, color = if (fromUser) p.bg else p.ink2)
            val color = if (fromUser) p.bg else if (error) p.bad else p.ink
            if (fromUser || error) Text(text, fontSize = 15.sp, color = color)
            else {
                val styled = remember(text) {
                    buildAnnotatedString { AgentFormat.spans(text).forEach { if (it.bold) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(it.text) } else append(it.text) } }
                }
                Text(styled, fontSize = 15.sp, color = color)
            }
        }
    }
}

/** What the assistant is doing right now, one line per step, like a tool log. */
@Composable
private fun Working(steps: List<String>) {
    val p = LocalPaper.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        steps.forEach { Text("▸ $it", fontSize = 12.sp, color = p.ink2) }
        Bubble("Working…", fromUser = false, error = false)
    }
}

@Composable
private fun MessageItem(m: ChatMessage, vm: AgentViewModel) {
    val p = LocalPaper.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (m.trace.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                m.trace.forEach { Text("▸ $it", fontSize = 12.sp, color = p.ink2) }
            }
        }
        Bubble(m.text, m.fromUser, m.error, m.hasPhoto)
        m.actions.forEach { a -> ActionCard(a, onConfirm = { vm.confirm(m.id, a.id) }, onSkip = { vm.skip(m.id, a.id) }, onUndo = { vm.undo(m.id, a.id) }) }
        val waiting = m.actions.count { it.pending }
        if (m.next.isNotBlank() && waiting >= 1 && m.actions.none { it.pending && it.destructive }) {
            Text("Next: " + m.next, fontSize = 12.sp, color = p.ink2)
            PaperButton("Do all steps", { vm.confirmTask(m.id) }, Modifier.fillMaxWidth(), small = true)
        }
        if (waiting >= 2) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                PaperButton("Confirm all ($waiting)", { vm.confirmAll(m.id) }, Modifier.weight(1f), small = true)
                PaperButton("Skip all", { vm.skipAll(m.id) }, Modifier.weight(1f), style = PaperButtonStyle.Ghost, small = true)
            }
        }
    }
}

@Composable
private fun ActionCard(a: AgentAction, onConfirm: () -> Unit, onSkip: () -> Unit, onUndo: () -> Unit) {
    val p = LocalPaper.current
    val red = a.destructive
    val shape = Wobble.Small
    val edge = if (red) p.bad else p.pen
    val faded = a.status == AgentAction.SKIPPED || a.status == AgentAction.REPLACED || a.status == AgentAction.UNDONE
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(if (red && a.pending) 2.dp else 1.dp, if (faded) p.line else edge, shape)
            .background(if (red && a.pending) p.surface2 else p.surface, shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            (if (red) "Delete · " else "") + a.summary,
            fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (faded) p.ink2 else if (red) p.bad else p.ink,
        )
        when (a.status) {
            AgentAction.PENDING -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                PaperButton(if (red) "Delete" else "Confirm", onConfirm, Modifier.weight(1f), style = if (red) PaperButtonStyle.Danger else PaperButtonStyle.Dark, small = true)
                PaperButton("Skip", onSkip, Modifier.weight(1f), style = PaperButtonStyle.Ghost, small = true)
            }
            AgentAction.DONE -> {
                Text("✓ " + a.result, fontSize = 13.sp, color = p.ink2)
                if (a.undoable) PaperButton("Undo", onUndo, style = PaperButtonStyle.Ghost, small = true)
            }
            AgentAction.UNDONE -> Text("↩ " + a.result, fontSize = 13.sp, color = p.ink2)
            AgentAction.FAILED -> Text("Could not do it: " + a.result, fontSize = 13.sp, color = p.bad)
            AgentAction.SKIPPED -> Text("Skipped", fontSize = 13.sp, color = p.ink2)
            else -> Text("Replaced by your next message", fontSize = 13.sp, color = p.ink2)
        }
    }
}
