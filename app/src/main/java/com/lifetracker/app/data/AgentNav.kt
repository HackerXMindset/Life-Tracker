package com.lifetracker.app.data

import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Opening a screen of the app from the chat ("show this month's stats", "open Rules"). The assistant only names the screen; the app shell
 * listens to [requests] and does the switching. Names are matched here, free of Android, so they can be tested.
 */
object AgentNav {
    /** A screen to open: a tab (by its title), or a page (by its name in the app) with the half to show ("data" or "settings"). */
    class Target(val tab: String?, val page: String?, val part: String, val label: String)

    private fun tab(title: String) = Target(title, null, "data", title)
    private fun page(name: String, part: String, label: String) = Target(null, name, part, label)

    private val tabs: Map<String, Target> = mapOf(
        "timeline" to tab("Timeline"), "today" to tab("Timeline"), "food" to tab("Food"), "meals" to tab("Food"), "habits" to tab("Habits"),
        "money" to tab("Money"), "budget" to tab("Money"), "budgets" to tab("Money"), "ai" to tab("AI"), "assistant" to tab("AI"), "chat" to tab("AI"),
        "stats" to tab("Stats"), "statistics" to tab("Stats"), "settings" to tab("Settings"),
    )

    private val pages: Map<String, Target> = mapOf(
        "steps" to page("Steps", "data", "Steps and sleep"), "sleep" to page("Steps", "data", "Steps and sleep"), "steps and sleep" to page("Steps", "data", "Steps and sleep"),
        "phone" to page("Phone", "data", "Phone usage"), "phone usage" to page("Phone", "data", "Phone usage"), "screen time" to page("Phone", "data", "Phone usage"),
        "calls" to page("Calls", "data", "Calls"), "charging" to page("Charging", "data", "Charging"),
        "places" to page("Location", "data", "Places"), "location" to page("Location", "data", "Places"), "map" to page("Location", "data", "Places"),
        "trips" to page("Trips", "data", "Trips"), "live" to page("Live", "data", "Live map"), "live map" to page("Live", "data", "Live map"),
        "rules" to page("Rules", "data", "Rules"), "goals" to page("Goals", "data", "Place goals"), "place goals" to page("Goals", "data", "Place goals"),
        "activities" to page("Activities", "data", "Timeline activities"), "appearance" to page("Appearance", "data", "Appearance"),
        "features" to page("Features", "data", "Features"), "lock" to page("Lock", "data", "Screen lock"), "screen lock" to page("Lock", "data", "Screen lock"),
        "backup" to page("Backup", "data", "Backup and data sources"), "recap" to page("Recap", "data", "Recap"),
        "money stats" to page("MoneyStats", "data", "Money stats"), "spending stats" to page("MoneyStats", "data", "Money stats"),
        "nutrients" to page("Nutrients", "data", "Nutrients"), "portions" to page("Portions", "data", "Portions"), "maps" to page("Maps", "data", "Maps"),
        "permissions" to page("Permissions", "data", "Permissions"), "logs" to page("Logs", "data", "Logs"), "ai settings" to page("Ai", "data", "AI settings"),
        "habit settings" to page("Habits", "data", "Habit settings"), "timeline settings" to page("Timeline", "data", "Timeline settings"),
    )

    /** Every screen name the assistant may use, for the prompt. */
    val NAMES: List<String> = (tabs.keys + pages.keys).sorted()

    private val noise = setOf("the", "tab", "screen", "page", "my", "open", "show")

    /** The screen a name means, or null. "the Money tab", "Rules" and "rules page" all work. */
    fun resolve(name: String): Target? {
        val whole = name.trim().lowercase(Locale.ROOT).replace(Regex("""\s+"""), " ")
        if (whole.isEmpty()) return null
        (pages[whole] ?: tabs[whole])?.let { return it }
        val key = whole.split(' ').filter { it.isNotEmpty() && it !in noise }.joinToString(" ")
        if (key.isEmpty()) return null
        return pages[key] ?: tabs[key]
    }

    private val flow = MutableStateFlow<Target?>(null)

    /** The screen waiting to be opened; the app shell clears it with [consume] once it has. */
    val requests: StateFlow<Target?> = flow

    fun open(target: Target) { flow.value = target }

    /** The extra a notification carries to open one chat of the assistant. */
    const val EXTRA_CHAT = "agent_chat"

    private val chatFlow = MutableStateFlow<String?>(null)

    /** A chat to open in the assistant tab (from a notification); the tab clears it with [consumeChat]. */
    val chatRequests: StateFlow<String?> = chatFlow

    fun openChat(id: String) {
        chatFlow.value = id
        resolve("assistant")?.let { open(it) }
    }

    fun consumeChat() { chatFlow.value = null }

    fun consume() { flow.value = null }
}
