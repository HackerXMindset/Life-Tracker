package com.lifetracker.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.lifetracker.app.data.AgentAction
import com.lifetracker.app.data.AgentHistory
import com.lifetracker.app.data.AgentRules
import com.lifetracker.app.data.AgentException
import com.lifetracker.app.data.AgentTools
import com.lifetracker.app.data.AppLog
import com.lifetracker.app.data.ChatMessage
import com.lifetracker.app.data.FoodAiSettings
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
    private val list = MutableStateFlow(AgentHistory.load(app))
    val messages: StateFlow<List<ChatMessage>> = list
    private val working = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = working

    private fun newId() = UUID.randomUUID().toString()

    private fun change(block: (List<ChatMessage>) -> List<ChatMessage>) {
        list.value = block(list.value)
        AgentHistory.save(context, list.value)
    }

    private fun ready(): Boolean = FoodAiSettings.key(context).isNotEmpty()

    fun needsKey(): Boolean = !ready()

    /** Sends what you typed or said, with a photo if you attached one. */
    fun send(text: String, photo: Uri?) {
        val said = text.trim()
        if ((said.isEmpty() && photo == null) || working.value) return
        val shown = said.ifEmpty { "(photo)" }
        // Whatever was still waiting for a yes is dropped: your new message is either a correction or a new thing.
        change { old ->
            old.map { m -> if (m.actions.any { it.pending }) m.copy(actions = m.actions.map { if (it.pending) it.copy(status = AgentAction.REPLACED) else it }) else m } +
                ChatMessage(newId(), true, shown, System.currentTimeMillis(), hasPhoto = photo != null)
        }
        working.value = true
        viewModelScope.launch {
            try {
                if (!ready()) throw PhotoAiException("Add your AI key first (Settings → AI). The assistant uses the same key as the food reader.")
                val jpeg = photo?.let { FoodPhotoAi.prepare(context, it) }
                val now = LocalDateTime.now()
                val clock = now.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + "%02d:%02d".format(now.hour, now.minute)
                val prompt = AgentRules.prompt(
                    AgentTools.snapshot(context), list.value.dropLast(1), shown, LocalDate.now().toString(), clock, photo != null,
                )
                val strong = AgentRules.needsStrong(said, photo != null)
                var turn = AgentRules.parse(FoodPhotoAi.ask(context, prompt, jpeg, strong), ::newId)
                if (turn.lookups.isNotEmpty() && turn.actions.isEmpty()) {
                    // It asked to see an older period: fetch the totals and let it answer once more, with the strong model.
                    val extra = turn.lookups.map { AgentTools.lookup(context, it) }.joinToString("\n\n")
                    val again = AgentRules.prompt(AgentTools.snapshot(context), list.value.dropLast(1), shown, LocalDate.now().toString(), clock, photo != null, extra)
                    turn = AgentRules.parse(FoodPhotoAi.ask(context, again, jpeg, true), ::newId)
                }
                // Meals go to the food reader now, so the card can show the calories before you confirm.
                val prepared = turn.actions.map { if (it.tool == "food_log") AgentTools.prepareFood(context, it, jpeg) else it }
                val turn2 = turn.copy(actions = prepared)
                val reply = turn2.reply.ifEmpty { if (turn2.actions.isEmpty()) "Done thinking, but I have nothing to do for that." else "Here is what I would do:" }
                change { it + ChatMessage(newId(), false, reply, System.currentTimeMillis(), actions = turn2.actions) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: PhotoAiException) {
                change { it + ChatMessage(newId(), false, e.message.orEmpty(), System.currentTimeMillis(), error = true) }
            } catch (e: Exception) {
                AppLog.e("Agent", "Chat failed: " + e.javaClass.simpleName + " " + e.message)
                change { it + ChatMessage(newId(), false, "Something went wrong: " + (e.message ?: e.javaClass.simpleName), System.currentTimeMillis(), error = true) }
            } finally {
                working.value = false
            }
        }
    }

    private fun setAction(messageId: String, actionId: String, status: String, result: String) {
        change { all ->
            all.map { m ->
                if (m.id != messageId) m else m.copy(actions = m.actions.map { if (it.id == actionId) it.copy(status = status, result = result) else it })
            }
        }
    }

    private suspend fun runOne(messageId: String, action: AgentAction): Boolean {
        return try {
            val result = AgentTools.run(context, action)
            setAction(messageId, action.id, AgentAction.DONE, result)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: AgentException) {
            setAction(messageId, action.id, AgentAction.FAILED, e.message.orEmpty())
            false
        } catch (e: Exception) {
            AppLog.e("Agent", action.tool + " failed: " + e.javaClass.simpleName + " " + e.message)
            setAction(messageId, action.id, AgentAction.FAILED, "Something went wrong: " + (e.message ?: e.javaClass.simpleName))
            false
        }
    }

    fun confirm(messageId: String, actionId: String) {
        val action = list.value.firstOrNull { it.id == messageId }?.actions?.firstOrNull { it.id == actionId && it.pending } ?: return
        viewModelScope.launch { runOne(messageId, action) }
    }

    /** Runs every waiting action of a message in order, and stops at the first one that fails (later ones may need it). */
    fun confirmAll(messageId: String) {
        val actions = list.value.firstOrNull { it.id == messageId }?.actions?.filter { it.pending }.orEmpty()
        if (actions.isEmpty()) return
        viewModelScope.launch {
            for (a in actions) if (!runOne(messageId, a)) break
        }
    }

    fun skip(messageId: String, actionId: String) = setAction(messageId, actionId, AgentAction.SKIPPED, "")

    fun skipAll(messageId: String) {
        change { all -> all.map { m -> if (m.id != messageId) m else m.copy(actions = m.actions.map { if (it.pending) it.copy(status = AgentAction.SKIPPED) else it }) } }
    }

    fun clear() {
        AgentHistory.clear(context)
        list.value = emptyList()
    }
}
