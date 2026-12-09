package com.lifetracker.app.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.json.JSONArray
import org.json.JSONObject

/** The small rules of one-off reminders set from the chat, free of Android so they can be tested. */
object AgentReminderRules {
    class Item(val id: String, val atMs: Long, val text: String)

    const val MAX = 50
    const val MAX_TEXT = 140

    fun encode(items: List<Item>): String {
        val a = JSONArray()
        items.forEach { a.put(JSONObject().put("id", it.id).put("at", it.atMs).put("text", it.text)) }
        return a.toString()
    }

    fun decode(text: String): List<Item> {
        val a = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val t = o.optString("text")
            if (t.isEmpty()) null else Item(o.optString("id"), o.optLong("at"), t)
        }
    }

    fun due(items: List<Item>, nowMs: Long): List<Item> = items.filter { it.atMs <= nowMs }

    fun next(items: List<Item>): Item? = items.minByOrNull { it.atMs }

    /** When a reminder asked for as a date and a time of day (or "in so many minutes") falls; throws when that is not possible. */
    fun whenMs(date: LocalDate?, minuteOfDay: Int?, inMinutes: Int?, nowMs: Long, zone: ZoneId): Long {
        val at = when {
            inMinutes != null -> {
                if (inMinutes < 1 || inMinutes > 60 * 24 * 365) throw AgentException("$inMinutes minutes is not a time I can set.")
                nowMs + inMinutes * 60_000L
            }
            minuteOfDay != null -> (date ?: Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()).atTime(minuteOfDay / 60, minuteOfDay % 60).atZone(zone).toInstant().toEpochMilli()
            else -> throw AgentException("I need a time (like 18:30) or a number of minutes from now.")
        }
        if (at <= nowMs) throw AgentException("That time has already passed.")
        return at
    }

    /** The reminders in words, for the snapshot. */
    fun lines(items: List<Item>, zone: ZoneId): List<String> =
        items.sortedBy { it.atMs }.map { i ->
            val t = Instant.ofEpochMilli(i.atMs).atZone(zone)
            "${t.toLocalDate()} ${"%02d:%02d".format(t.hour, t.minute)} ${i.text}"
        }
}

/** Reminders set by the assistant: kept here, rung by one alarm for the next one due. */
object AgentReminders {
    const val ACTION = "com.lifetracker.app.AGENT_REMINDER"
    private const val SCHEME = "lifetracker-agentnudge"
    private const val PREFS = "agent_reminders"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun list(context: Context): List<AgentReminderRules.Item> = AgentReminderRules.decode(prefs(context).getString("items", "").orEmpty())

    private fun save(context: Context, items: List<AgentReminderRules.Item>) = prefs(context).edit().putString("items", AgentReminderRules.encode(items)).apply()

    fun add(context: Context, text: String, atMs: Long): AgentReminderRules.Item {
        val items = list(context)
        if (items.size >= AgentReminderRules.MAX) throw AgentException("There are already ${AgentReminderRules.MAX} reminders. Delete some first.")
        val item = AgentReminderRules.Item("r$atMs-${items.size}", atMs, text.trim().take(AgentReminderRules.MAX_TEXT))
        save(context, items + item)
        rearm(context)
        return item
    }

    fun remove(context: Context, id: String) {
        save(context, list(context).filter { it.id != id })
        rearm(context)
    }

    private fun pending(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 1,
        Intent(context, AgentNudgeReceiver::class.java).setAction(ACTION).setData(Uri.parse("$SCHEME://reminder")),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** One alarm for the next reminder (a late one rings in a few seconds), or none. */
    fun rearm(context: Context) {
        val app = context.applicationContext
        val p = pending(app)
        val next = if (Features.isOn(app, Feature.AGENT)) AgentReminderRules.next(list(app)) else null
        if (next == null) {
            runCatching { app.getSystemService(AlarmManager::class.java).cancel(p) }
            p.cancel()
            return
        }
        val at = maxOf(next.atMs, System.currentTimeMillis() + 5_000L)
        HabitReminderScheduler.setAlarm(app, LocalDateTime.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault()), p)
    }

    /** Shows every reminder that is due, forgets them and sets the alarm for the next. */
    fun ring(context: Context) {
        val app = context.applicationContext
        try {
            if (Features.isOn(app, Feature.AGENT)) {
                val items = list(app)
                val due = AgentReminderRules.due(items, System.currentTimeMillis() + 30_000L)
                due.forEach { AgentNudgeNotifier.post(app, "reminder-${it.id}", "Reminder", it.text) }
                if (due.isNotEmpty()) save(app, items.filter { i -> due.none { it.id == i.id } })
            }
        } finally {
            rearm(app)
        }
    }
}
