package com.lifetracker.app.data

import android.content.Context
import java.io.File
import java.util.UUID

/**
 * The chats with the assistant, kept on the phone so they are still there tomorrow. They live in a small settings file
 * ("agent_chat"): a list of chats, the one that is open, and one entry of messages per chat, so the one backup takes them along.
 * Each chat is separate: the assistant only sees the chat you are in. A chat saved by an earlier version (one conversation, in this
 * settings file or in a plain file) becomes the first chat the first time it is read.
 */
object AgentHistory {
    private const val PREFS = "agent_chat"
    private const val INDEX = "chats"
    private const val CURRENT = "current"
    private const val LEGACY = "messages"
    private const val OLD_FILE = "agent_chat.json"
    private const val KEEP = 200
    private const val KEEP_CHATS = 60

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun key(id: String) = "chat_$id"

    private fun summaryKey(id: String) = "summary_$id"

    /** A short summary of the older messages of a chat; [upTo] is the id of the last message it covers. */
    class Summary(val upTo: String, val text: String)

    fun summary(context: Context, id: String): Summary {
        val o = prefs(context).getString(summaryKey(id), null)?.let { runCatching { org.json.JSONObject(it) }.getOrNull() } ?: return Summary("", "")
        return Summary(o.optString("upTo"), o.optString("text"))
    }

    fun saveSummary(context: Context, id: String, s: Summary) {
        prefs(context).edit().putString(summaryKey(id), org.json.JSONObject().put("upTo", s.upTo).put("text", s.text).toString()).apply()
    }

    /** The chats, newest first. The first call after an update moves an old single conversation into a chat. */
    fun chats(context: Context): List<ChatInfo> {
        val p = prefs(context)
        val saved = p.getString(INDEX, null)
        if (saved != null) return AgentRules.chatsFromJson(saved).sortedByDescending { it.updated }
        val legacy = p.getString(LEGACY, null)
            ?: File(context.applicationContext.filesDir, OLD_FILE).takeIf { it.exists() }?.let { f -> runCatching { f.readText() }.getOrNull() }
        runCatching { File(context.applicationContext.filesDir, OLD_FILE).delete() }
        val messages = legacy?.let { AgentRules.fromJson(it) }.orEmpty()
        if (messages.isEmpty()) return emptyList()
        val chat = ChatInfo(UUID.randomUUID().toString(), AgentRules.titleFor(messages.firstOrNull { it.fromUser }?.text.orEmpty()), messages.last().time)
        p.edit().remove(LEGACY).putString(key(chat.id), AgentRules.toJson(messages)).putString(INDEX, AgentRules.chatsToJson(listOf(chat))).putString(CURRENT, chat.id).apply()
        return listOf(chat)
    }

    /** The id of the chat that was open last, if it still exists. */
    fun current(context: Context): String? {
        val all = chats(context)
        val id = prefs(context).getString(CURRENT, null)
        return all.firstOrNull { it.id == id }?.id ?: all.firstOrNull()?.id
    }

    fun setCurrent(context: Context, id: String) {
        prefs(context).edit().putString(CURRENT, id).apply()
    }

    fun load(context: Context, id: String): List<ChatMessage> =
        prefs(context).getString(key(id), null)?.let { AgentRules.fromJson(it) }.orEmpty()

    /** Saves a chat's messages and moves it to the top of the list; a chat's name comes from its first message. */
    fun save(context: Context, id: String, messages: List<ChatMessage>) {
        val all = chats(context)
        val old = all.firstOrNull { it.id == id }
        val title = old?.title?.takeIf { it != AgentRules.NEW_TITLE } ?: AgentRules.titleFor(messages.firstOrNull { it.fromUser }?.text.orEmpty())
        val info = ChatInfo(id, title, messages.lastOrNull()?.time ?: System.currentTimeMillis())
        val next = (listOf(info) + all.filter { it.id != id }).take(KEEP_CHATS)
        val editor = prefs(context).edit().putString(key(id), AgentRules.toJson(messages.takeLast(KEEP))).putString(INDEX, AgentRules.chatsToJson(next))
        all.drop(KEEP_CHATS - 1).filter { it.id != id }.forEach { editor.remove(key(it.id)).remove(summaryKey(it.id)) }
        editor.apply()
    }

    /** Makes an empty chat and opens it. */
    fun create(context: Context): ChatInfo {
        val info = ChatInfo(UUID.randomUUID().toString(), AgentRules.NEW_TITLE, System.currentTimeMillis())
        val next = (listOf(info) + chats(context)).take(KEEP_CHATS)
        prefs(context).edit().putString(INDEX, AgentRules.chatsToJson(next)).putString(CURRENT, info.id).apply()
        return info
    }

    /** Makes a chat with a name of its own (the assistant's check-ins and tasks go there) without opening it. */
    fun createNamed(context: Context, title: String): ChatInfo {
        val info = ChatInfo(UUID.randomUUID().toString(), title, System.currentTimeMillis())
        val next = (listOf(info) + chats(context)).take(KEEP_CHATS)
        prefs(context).edit().putString(INDEX, AgentRules.chatsToJson(next)).apply()
        return info
    }

    fun delete(context: Context, id: String) {
        val next = chats(context).filter { it.id != id }
        val editor = prefs(context).edit().remove(key(id)).remove(summaryKey(id)).putString(INDEX, AgentRules.chatsToJson(next))
        if (prefs(context).getString(CURRENT, null) == id) editor.remove(CURRENT)
        editor.apply()
    }

    /** Empties one chat but keeps it in the list. */
    fun clear(context: Context, id: String) {
        prefs(context).edit().remove(key(id)).remove(summaryKey(id)).apply()
    }
}
