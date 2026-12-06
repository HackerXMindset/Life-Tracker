package com.lifetracker.app.data

import android.content.Context
import java.io.File

/**
 * The chat with the assistant, kept on the phone so it is still there tomorrow. It lives in a small settings file ("agent_chat"),
 * so the one backup takes it along. The Clear button in the chat empties it. A chat saved by the first version (a plain file) is
 * moved over the first time it is read.
 */
object AgentHistory {
    private const val PREFS = "agent_chat"
    private const val KEY = "messages"
    private const val OLD_FILE = "agent_chat.json"
    private const val KEEP = 200

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context): List<ChatMessage> {
        val saved = prefs(context).getString(KEY, null)
        if (saved != null) return AgentRules.fromJson(saved)
        val old = File(context.applicationContext.filesDir, OLD_FILE)
        if (!old.exists()) return emptyList()
        val messages = runCatching { AgentRules.fromJson(old.readText()) }.getOrDefault(emptyList())
        if (messages.isNotEmpty()) save(context, messages)
        runCatching { old.delete() }
        return messages
    }

    fun save(context: Context, messages: List<ChatMessage>) {
        prefs(context).edit().putString(KEY, AgentRules.toJson(messages.takeLast(KEEP))).apply()
    }

    fun clear(context: Context) {
        prefs(context).edit().remove(KEY).apply()
        runCatching { File(context.applicationContext.filesDir, OLD_FILE).delete() }
    }
}
