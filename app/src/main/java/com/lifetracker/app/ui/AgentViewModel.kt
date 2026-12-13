package com.lifetracker.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lifetracker.app.data.AgentAction
import com.lifetracker.app.data.AgentAutopilot
import com.lifetracker.app.data.AgentMemory
import com.lifetracker.app.data.AgentMemoryIndex
import com.lifetracker.app.data.AgentTurn
import com.lifetracker.app.data.AgentHistory
import com.lifetracker.app.data.AgentLookup
import com.lifetracker.app.data.AgentRules
import com.lifetracker.app.data.AgentSteps
import com.lifetracker.app.data.AgentException
import com.lifetracker.app.data.AgentTools
import com.lifetracker.app.data.AgentVisibility
import com.lifetracker.app.data.AppLog
import com.lifetracker.app.data.ChatInfo
import com.lifetracker.app.data.ChatMessage
import com.lifetracker.app.data.FoodAiSettings
import com.lifetracker.app.data.KeyUse
import com.lifetracker.app.data.FoodPhotoAi
import com.lifetracker.app.data.PhotoAiException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** The assistant chat: sends what you say with the app's data to the AI, shows what it proposes, and runs it only when you confirm. */
class AgentViewModel(app: Application) : AndroidViewModel(app) {
    private val context = app
    private val openId = MutableStateFlow(AgentHistory.current(app) ?: AgentHistory.create(app).id)
    private val list = MutableStateFlow(AgentHistory.load(app, openId.value))
    val messages: StateFlow<List<ChatMessage>> = list
    private val chatList = MutableStateFlow(AgentHistory.chats(app))
    val chats: StateFlow<List<ChatInfo>> = chatList
    val currentId: StateFlow<String> = openId
    private val working = MutableStateFlow(false)

    /** The steps of the turn that is running now, shown while you wait. */
    private val live = MutableStateFlow<List<String>>(emptyList())
    val busy: StateFlow<Boolean> = working
    val liveSteps: StateFlow<List<String>> = live

    private fun newId() = UUID.randomUUID().toString()

    /** Changes the messages of one chat: the open one is shown at once, any other is changed on disk. */
    private fun update(chatId: String, block: (List<ChatMessage>) -> List<ChatMessage>) {
        if (chatId == openId.value) {
            list.value = block(list.value)
            AgentHistory.save(context, chatId, list.value)
        } else {
            AgentHistory.save(context, chatId, block(AgentHistory.load(context, chatId)))
        }
        chatList.value = AgentHistory.chats(context)
    }

    private fun messagesOf(chatId: String): List<ChatMessage> = if (chatId == openId.value) list.value else AgentHistory.load(context, chatId)

    /** Cards still waiting in a chat you leave are dropped: the data may have changed by the time you come back. */
    private fun expirePending(chatId: String) {
        if (messagesOf(chatId).none { m -> m.actions.any { it.pending } }) return
        update(chatId) { all -> all.map { m -> m.copy(actions = m.actions.map { if (it.pending) it.copy(status = AgentAction.REPLACED) else it }) } }
    }

    private fun open(id: String) {
        openId.value = id
        list.value = AgentHistory.load(context, id)
        AgentHistory.setCurrent(context, id)
        chatList.value = AgentHistory.chats(context)
    }

    /** Starts a new, empty chat (unless the open one is already empty). */
    fun newChat() {
        if (working.value || list.value.isEmpty()) return
        expirePending(openId.value)
        open(AgentHistory.create(context).id)
    }

    /** Opens a chat the assistant wrote into while you were away (or reloads it when it is already open). */
    fun showChat(id: String) {
        if (working.value || AgentHistory.chats(context).none { it.id == id }) return
        if (id == openId.value) {
            list.value = AgentHistory.load(context, id)
            chatList.value = AgentHistory.chats(context)
        } else {
            expirePending(openId.value)
            open(id)
        }
    }

    fun openChat(id: String) {
        if (working.value || id == openId.value || chatList.value.none { it.id == id }) return
        expirePending(openId.value)
        open(id)
    }

    fun deleteChat(id: String) {
        if (working.value) return
        AgentHistory.delete(context, id)
        if (id == openId.value) {
            val next = AgentHistory.chats(context).firstOrNull()?.id ?: AgentHistory.create(context).id
            open(next)
        } else {
            chatList.value = AgentHistory.chats(context)
        }
    }

    private fun ready(): Boolean = FoodAiSettings.anyReady(context, KeyUse.ASSISTANT)

    fun needsKey(): Boolean = !ready()

    /** Sends what you typed or said, with a photo if you attached one. */
    fun send(text: String, photo: Uri?) {
        val said = text.trim()
        if ((said.isEmpty() && photo == null) || working.value) return
        val shown = said.ifEmpty { "(photo)" }
        val chatId = openId.value
        // Whatever was still waiting for a yes is dropped: your new message is either a correction or a new thing.
        update(chatId) { old ->
            old.map { m -> if (m.actions.any { it.pending }) m.copy(actions = m.actions.map { if (it.pending) it.copy(status = AgentAction.REPLACED) else it }) else m } +
                ChatMessage(newId(), true, shown, System.currentTimeMillis(), hasPhoto = photo != null)
        }
        steps = 0
        autoRun = false
        launchTurn(chatId, said, shown, photo, false)
    }

    /** How many automatic follow-up turns this job has had, and whether the user approved the whole task (see [confirmTask]). */
    private var steps = 0
    private var autoRun = false

    /** One turn: asks the AI (with lookups, checks and cards) and adds its answer. [continuation]: not a message of the user but the next step of a job. */
    private fun launchTurn(chatId: String, said: String, shown: String, photo: Uri?, continuation: Boolean) {
        if (!continuation) viewModelScope.launch {
            try {
                AgentMemoryIndex.tidyIfDue(context, System.currentTimeMillis())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.e("Agent", "Could not tidy the memory: " + e.javaClass.simpleName + " " + e.message)
            }
        }
        working.value = true
        viewModelScope.launch {
            var made: ChatMessage? = null
            val trace = ArrayList<String>()
            fun note(step: String) {
                trace += step
                live.value = trace.toList()
            }
            live.value = if (continuation) listOf("Next step: " + said.take(80)) else emptyList()
            try {
                if (!ready()) throw PhotoAiException("Add your AI key first (Settings → AI). The assistant uses the same key as the food reader.")
                val jpeg = photo?.let { FoodPhotoAi.prepare(context, it) }
                val now = LocalDateTime.now()
                val clock = now.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + "%02d:%02d".format(now.hour, now.minute)
                val past = if (continuation) messagesOf(chatId) else messagesOf(chatId).dropLast(1)
                val sum = AgentHistory.summary(context, chatId)
                // Always the same: what the app holds now, the chat (older part as a summary), and what this turn adds.
                // What it remembers from earlier chats that fits this message (and the pinned facts), read once for the whole turn.
                val memoryBlock = if (said.isEmpty()) "" else {
                    val chosen = AgentMemoryIndex.recall(context, said, System.currentTimeMillis())
                    if (chosen.isNotEmpty()) AgentMemory.update(context) { AgentMemory.markUsed(it, chosen.map { f -> f.id }.toSet(), System.currentTimeMillis()) }
                    AgentMemory.block(chosen)
                }
                suspend fun promptFor(extra: String = "", problems: String = "", left: Int = 0) = AgentRules.prompt(
                    AgentTools.snapshot(context), AgentRules.historyFor(past, sum.upTo), shown, LocalDate.now().toString(), clock, photo != null,
                    extra, problems, left, sum.text, AgentVisibility.offLabels(context), memoryBlock,
                )
                val prompt = promptFor()
                val strong = continuation || AgentRules.needsStrong(said, photo != null)
                // An answer that cannot be read is asked for again once; it is never shown as code.
                suspend fun askTurn(text: String, useStrong: Boolean): AgentTurn {
                    var t = AgentRules.parse(FoodPhotoAi.ask(context, text, jpeg, useStrong), ::newId)
                    if (t.broken) {
                        note("Its answer was garbled, asking again")
                        t = AgentRules.parse(FoodPhotoAi.ask(context, text + AgentRules.BROKEN_NOTE, jpeg, true), ::newId)
                    }
                    return if (t.broken) AgentTurn("I could not read my own answer just now. Please say it again, or a bit shorter.", emptyList()) else t
                }
                var turn = askTurn(prompt, strong)
                // It may ask to see more first (an older period, or entries found by person, tag, amount...): the app fetches what it asked
                // for and lets it answer again, up to three times. A reply that only promises ("let me look it up") is sent back once.
                var extra = ""
                var rounds = 0
                var nudged = false
                while (true) {
                    val left = AgentRules.MAX_LOOKUPS - rounds
                    if (turn.lookups.isNotEmpty() && turn.actions.isEmpty() && left > 0) {
                        rounds += 1
                        turn.lookups.forEach { note("Looked up " + AgentSteps.lookupLabel(it)) }
                        extra = (extra + "\n\n" + turn.lookups.map { AgentTools.lookup(context, it) }.joinToString("\n\n")).trim().take(24000)
                        val again = promptFor(extra, "", left - 1)
                        turn = askTurn(again, true)
                    } else if (!nudged && turn.actions.isEmpty() && turn.lookups.isEmpty() && AgentRules.promises(turn.reply)) {
                        nudged = true
                        note("It only promised, so asking it to do it")
                        val note = "- You wrote \"${turn.reply.take(160)}\" but returned no actions and no lookup, so nothing happened. Do it now: return the actions (or the lookup), or say plainly why you cannot."
                        val again = promptFor(extra, note, left.coerceAtLeast(0))
                        turn = askTurn(again, true)
                    } else break
                }
                if (turn.actions.isEmpty() && AgentRules.promises(turn.reply)) turn = turn.copy(reply = turn.reply + "\n(Nothing was changed. Tell me exactly what to do, or try again.)")
                // Every action is checked against the app first (does the entry, habit or category exist?). If something is wrong the
                // model gets one chance to fix it; whatever still fails is shown as a failed card instead of a confirm card.
                var problems = turn.actions.mapNotNull { a -> AgentTools.validate(context, a)?.let { a to it } }
                if (problems.isNotEmpty()) {
                    note("Fixing: " + problems.first().second.take(90))
                    val note = problems.joinToString("\n") { (a, why) -> "- ${a.tool} ${a.args}: $why" }
                    // For a money entry it could not find, hand over the last 90 days of entries with their refs.
                    val entries = if (problems.any { it.first.tool.startsWith("money_") }) {
                        AgentTools.lookup(context, AgentLookup("entries", LocalDate.now().minusDays(90).toString(), LocalDate.now().toString()))
                    } else ""
                    val fixPrompt = promptFor(entries.ifEmpty { extra }, note)
                    turn = askTurn(fixPrompt, strong)
                    problems = turn.actions.mapNotNull { a -> AgentTools.validate(context, a)?.let { a to it } }
                }
                val bad = problems.associate { it.first.id to it.second }
                // Last look at each card: meals go to the food reader (calories before you confirm), bulk changes find their entries, and
                // single entry changes are described from the real entry.
                val prepared = turn.actions.map { if (it.id in bad) it.copy(status = AgentAction.FAILED, result = bad.getValue(it.id)) else it }.map {
                    if (it.pending) AgentTools.prepare(context, it, jpeg) else it
                }
                val turn2 = turn.copy(actions = prepared, next = if (prepared.isEmpty()) "" else turn.next)
                val reply = turn2.reply.ifEmpty { if (turn2.actions.isEmpty()) "I could not work that out. Tell me a bit more, for example a name, an amount or a date." else "Here is what I would do:" }
                if (turn2.actions.isNotEmpty()) note("Prepared ${turn2.actions.size} card${if (turn2.actions.size == 1) "" else "s"}")
                val message = ChatMessage(newId(), false, reply, System.currentTimeMillis(), actions = turn2.actions, next = turn2.next, trace = trace.toList())
                update(chatId) { it + message }
                made = message
                foldHistory(chatId)
                if (!continuation && !message.error) rememberFrom(said, reply)
            } catch (e: CancellationException) {
                throw e
            } catch (e: PhotoAiException) {
                update(chatId) { it + ChatMessage(newId(), false, e.message.orEmpty(), System.currentTimeMillis(), error = true) }
            } catch (e: Exception) {
                AppLog.e("Agent", "Chat failed: " + e.javaClass.simpleName + " " + e.message)
                update(chatId) { it + ChatMessage(newId(), false, "Something went wrong: " + (e.message ?: e.javaClass.simpleName), System.currentTimeMillis(), error = true) }
            } finally {
                working.value = false
                live.value = emptyList()
            }
            made?.let { afterTurn(chatId, it) }
        }
    }

    /** With "do all steps" on, a step with nothing destructive runs by itself and the job goes on; anything else waits for you. */
    private suspend fun afterTurn(chatId: String, m: ChatMessage) {
        if (!autoRun && !AgentAutopilot.on(context)) return
        val todo = m.actions.filter { it.pending }
        if (todo.any { it.destructive }) {
            autoRun = false
            return
        }
        for (a in todo) if (!runOne(chatId, m.id, a)) break
        continueIfNeeded(chatId, m.id)
    }

    /** After the actions of a message are settled: if the assistant named a next step, shows it what happened and asks again (a job of several steps). */
    private fun continueIfNeeded(chatId: String, messageId: String) {
        val m = messagesOf(chatId).firstOrNull { it.id == messageId } ?: return
        if (m.next.isBlank() || m.actions.any { it.pending }) return
        if (m.actions.any { it.status == AgentAction.SKIPPED || it.status == AgentAction.REPLACED }) {
            autoRun = false
            return
        }
        if (!AgentSteps.shouldContinue(m, steps)) {
            autoRun = false
            update(chatId) { it + ChatMessage(newId(), false, "I stopped after ${AgentSteps.MAX_STEPS} steps. Tell me to continue if there is more to do.", System.currentTimeMillis()) }
            return
        }
        steps += 1
        launchTurn(chatId, m.next, AgentSteps.continuation(m), null, true)
    }

    /** Runs the waiting actions and lets the assistant carry on with the rest of the job by itself, until it is finished (or something needs a yes). */
    fun confirmTask(messageId: String) {
        val m = list.value.firstOrNull { it.id == messageId } ?: return
        if (m.actions.none { it.pending } || m.actions.any { it.pending && it.destructive }) return
        autoRun = true
        confirmAll(messageId)
    }

    /** When a chat has grown long, the older messages are folded into a short summary (by the quick model); a failure just tries again next time. */
    /** After an exchange, asks a quick model whether something lasting was said, and merges what it finds into the memory. */
    private fun rememberFrom(said: String, reply: String) {
        if (!AgentMemory.auto(context) || !AgentMemory.worthExtracting(said)) return
        viewModelScope.launch {
            try {
                val similar = AgentMemory.relevant(AgentMemory.load(context), said, System.currentTimeMillis(), 8)
                val ops = AgentMemory.parseOps(FoodPhotoAi.ask(context, AgentMemory.extractPrompt(said, reply, similar), null, false))
                if (ops.isNotEmpty()) {
                    AgentMemory.update(context) { AgentMemory.merge(it, ops, System.currentTimeMillis()) { newId().take(6) } }
                    AgentMemoryIndex.sync(context)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.e("Agent", "Could not update the memory: " + e.javaClass.simpleName + " " + e.message)
            }
        }
    }

    private fun foldHistory(chatId: String) {
        viewModelScope.launch {
            try {
                val sum = AgentHistory.summary(context, chatId)
                val fold = AgentRules.toFold(messagesOf(chatId), sum.upTo)
                if (fold.isEmpty()) return@launch
                val text = AgentRules.parseSummary(FoodPhotoAi.ask(context, AgentRules.summaryPrompt(sum.text, fold), null, false))
                if (text.isNotBlank()) AgentHistory.saveSummary(context, chatId, AgentHistory.Summary(fold.last().id, text))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.e("Agent", "Could not summarize a chat: " + e.javaClass.simpleName + " " + e.message)
            }
        }
    }

    private fun setAction(chatId: String, messageId: String, actionId: String, status: String, result: String, undo: String = "") {
        update(chatId) { all ->
            all.map { m ->
                if (m.id != messageId) m else m.copy(actions = m.actions.map { if (it.id == actionId) it.copy(status = status, result = result, undo = undo) else it })
            }
        }
    }

    private suspend fun runOne(chatId: String, messageId: String, action: AgentAction): Boolean {
        return try {
            val done = AgentTools.run(context, action)
            setAction(chatId, messageId, action.id, AgentAction.DONE, done.result, done.undo)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: AgentException) {
            setAction(chatId, messageId, action.id, AgentAction.FAILED, e.message.orEmpty())
            false
        } catch (e: Exception) {
            AppLog.e("Agent", action.tool + " failed: " + e.javaClass.simpleName + " " + e.message)
            setAction(chatId, messageId, action.id, AgentAction.FAILED, "Something went wrong: " + (e.message ?: e.javaClass.simpleName))
            false
        }
    }

    fun confirm(messageId: String, actionId: String) {
        val action = list.value.firstOrNull { it.id == messageId }?.actions?.firstOrNull { it.id == actionId && it.pending } ?: return
        val chatId = openId.value
        viewModelScope.launch {
            runOne(chatId, messageId, action)
            continueIfNeeded(chatId, messageId)
        }
    }

    /** Runs every waiting action of a message in order, and stops at the first one that fails (later ones may need it). */
    fun confirmAll(messageId: String) {
        val actions = list.value.firstOrNull { it.id == messageId }?.actions?.filter { it.pending }.orEmpty()
        if (actions.isEmpty()) return
        val chatId = openId.value
        viewModelScope.launch {
            for (a in actions) if (!runOne(chatId, messageId, a)) break
            continueIfNeeded(chatId, messageId)
        }
    }

    /** Takes back something the assistant did (a money entry, a meal, a Timeline entry, a habit check or water). */
    fun undo(messageId: String, actionId: String) {
        val action = list.value.firstOrNull { it.id == messageId }?.actions?.firstOrNull { it.id == actionId && it.undoable } ?: return
        val chatId = openId.value
        viewModelScope.launch {
            try {
                val result = AgentTools.undo(context, action)
                setAction(chatId, messageId, action.id, AgentAction.UNDONE, result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setAction(chatId, messageId, action.id, AgentAction.FAILED, "Could not undo it: " + (e.message ?: e.javaClass.simpleName))
            }
        }
    }

    fun skip(messageId: String, actionId: String) {
        autoRun = false
        setAction(openId.value, messageId, actionId, AgentAction.SKIPPED, "")
    }

    fun skipAll(messageId: String) {
        autoRun = false
        update(openId.value) { all -> all.map { m -> if (m.id != messageId) m else m.copy(actions = m.actions.map { if (it.pending) it.copy(status = AgentAction.SKIPPED) else it }) } }
    }

    /** Empties the open chat (it stays in the list). */
    fun clear() {
        AgentHistory.clear(context, openId.value)
        list.value = emptyList()
    }
}
