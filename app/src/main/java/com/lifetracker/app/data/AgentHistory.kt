package com.lifetracker.app.data

import android.content.Context
import java.io.File

/** The chat with the assistant, kept in one file on the phone so it is still there tomorrow. The Clear button in the chat empties it. */
object AgentHistory {
    private const val NAME = "agent_chat.json"
    private const val KEEP = 300

    private fun file(context: Context) = File(context.applicationContext.filesDir, NAME)

    fun load(context: Context): List<ChatMessage> =
        runCatching { file(context).takeIf { it.exists() }?.readText()?.let { AgentRules.fromJson(it) } }.getOrNull().orEmpty()

    fun save(context: Context, messages: List<ChatMessage>) {
        runCatching {
            val f = file(context)
            val tmp = File(f.parentFile, "$NAME.tmp")
            tmp.writeText(AgentRules.toJson(messages.takeLast(KEEP)))
            if (!tmp.renameTo(f)) { f.writeText(tmp.readText()); tmp.delete() }
        }
    }

    fun clear(context: Context) {
        runCatching { file(context).delete() }
    }
}
