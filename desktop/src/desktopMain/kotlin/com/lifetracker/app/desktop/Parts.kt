package com.lifetracker.app.desktop

/**
 * The parts of Kairos on the PC that can be switched off, as the phone's Features does. Off hides the part and stops what it
 * does by itself; what was saved is kept. Everything starts on.
 */
enum class Part(val id: String, val title: String, val hint: String, val tab: Tab? = null) {
    Timeline("timeline", "Timeline", "Hides the tab. Tracking goes on: it has its own pause switch under Tracking.", Tab.Timeline),
    Focus("focus", "Focus timer", "Hides the tab. A running session is ended (and kept, if over 30 seconds), and nothing rings.", Tab.Focus),
    Food("food", "Food", "Hides the tab.", Tab.Food),
    Habits("habits", "Habits", "Hides the tab. No reminders, and habits and their notes are not synced with the phone.", Tab.Habits),
    Money("money", "Money", "Hides the tab. Monthly items are not added by themselves.", Tab.Money),
    Stats("stats", "Stats", "Hides the tab.", Tab.Stats),
    Websites("websites", "Websites from Brave", "Kairos stops listening to the extension, so no website is recorded."),
    Ai("ai", "AI (food reader and Ask)", "Hides the Ask tab and \"Describe or photo\" on the Food page, so nothing is sent to an AI.", Tab.Ask),
}

/** The small rules around the switches, apart from the screens so they can be tested. */
object Parts {
    fun isOn(prefs: DesktopPrefs, part: Part): Boolean = part.id !in prefs.offParts

    fun set(prefs: DesktopPrefs, part: Part, on: Boolean): DesktopPrefs =
        prefs.copy(offParts = if (on) prefs.offParts - part.id else prefs.offParts + part.id)

    /** The tabs that are showing. Settings belongs to no part, so it is always there. */
    fun tabs(prefs: DesktopPrefs): List<Tab> = Tab.entries.filter { tab -> Part.entries.none { it.tab == tab && !isOn(prefs, it) } }

    /** [wanted] if it is showing, otherwise the first tab that is. */
    fun landing(wanted: Tab, showing: List<Tab>): Tab = if (wanted in showing) wanted else showing.first()
}
