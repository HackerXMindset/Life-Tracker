package com.lifetracker.app.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import com.lifetracker.app.search.Hit
import java.time.LocalDate

/** What a keyboard shortcut asks for. */
sealed interface Command {
    /** The [index]th tab in the sidebar, from 0. */
    data class OpenTab(val index: Int) : Command
    data object Search : Command
    data object Settings : Command
    data object Close : Command
    data class MoveDay(val days: Long) : Command
    data object Today : Command
}

object Shortcuts {
    private val NUMBERS = listOf(
        Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine,
    )
    private val PAD = listOf(
        Key.NumPad1, Key.NumPad2, Key.NumPad3, Key.NumPad4, Key.NumPad5, Key.NumPad6, Key.NumPad7, Key.NumPad8, Key.NumPad9,
    )

    const val HELP = "Ctrl+F searches everything. Ctrl+1 to 7 open the tabs and Ctrl+comma opens Settings. " +
        "On the Timeline, Alt+Left and Alt+Right move a day and Alt+Home is today. Esc closes the search."

    /** Null when the keys mean nothing here. Ctrl with Alt is AltGr, which types characters, so it is left alone. */
    fun of(key: Key, ctrl: Boolean, alt: Boolean, shift: Boolean): Command? = when {
        shift -> null
        ctrl && !alt -> when (key) {
            Key.F, Key.K -> Command.Search
            Key.Comma -> Command.Settings
            else -> {
                val number = maxOf(NUMBERS.indexOf(key), PAD.indexOf(key))
                if (number >= 0) Command.OpenTab(number) else null
            }
        }
        alt && !ctrl -> when (key) {
            Key.DirectionLeft -> Command.MoveDay(-1)
            Key.DirectionRight -> Command.MoveDay(1)
            Key.MoveHome -> Command.Today
            else -> null
        }
        !ctrl && !alt && key == Key.Escape -> Command.Close
        else -> null
    }
}

/** Where the window is looking: the tab, the Timeline's day and whether search is open. */
class Nav {
    var tab by mutableStateOf(Tab.Timeline)
        private set
    var searching by mutableStateOf(false)

    /** The Timeline's day. Null follows "today". */
    val day = mutableStateOf<LocalDate?>(null)

    fun open(to: Tab) {
        if (to != tab) day.value = null
        tab = to
        searching = false
    }

    /** Opens the page of a search result, on its day where the page has one. A day still to come is shown from today. */
    fun show(hit: Hit, today: LocalDate) {
        open(hit.kind.tab)
        if (hit.kind.tab == Tab.Timeline) day.value = hit.date?.takeIf { it.isBefore(today) }
    }

    /** False when the command does not apply right now, so the keys go on to whatever has them. */
    fun handle(command: Command, showing: List<Tab>, today: LocalDate, canSearch: Boolean = true): Boolean {
        when (command) {
            is Command.OpenTab -> open(showing.getOrNull(command.index) ?: return false)
            Command.Settings -> open(Tab.Settings)
            Command.Search -> if (canSearch) searching = true else return false
            Command.Close -> if (searching) searching = false else return false
            is Command.MoveDay -> {
                if (searching || Parts.landing(tab, showing) != Tab.Timeline) return false
                val to = DayMove.by(day.value ?: today, today, command.days)
                day.value = to
            }
            Command.Today -> {
                if (searching || Parts.landing(tab, showing) != Tab.Timeline) return false
                day.value = null
            }
        }
        return true
    }
}

private object DayMove {
    /** [from] moved by [days]; null (follow today) from today on. */
    fun by(from: LocalDate, today: LocalDate, days: Long): LocalDate? = from.plusDays(days).takeIf { it.isBefore(today) }
}
