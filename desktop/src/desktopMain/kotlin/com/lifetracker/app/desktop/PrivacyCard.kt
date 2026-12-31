package com.lifetracker.app.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.Wobble
import java.time.LocalDate
import kotlinx.coroutines.launch

/** What is kept, where, and the way to take it out again. */
@Composable
fun PrivacyCard(
    recordTitles: Boolean,
    folder: String,
    onErase: suspend (LocalDate, LocalDate) -> Int,
    modifier: Modifier = Modifier,
    today: () -> LocalDate = LocalDate::now,
) {
    val p = LocalPaper.current
    PaperCard(modifier) {
        Text("What is recorded", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        Spacer(Modifier.height(6.dp))
        PrivacyText.recorded(recordTitles).forEach { Text("• $it", fontSize = 13.sp, color = p.ink) }
        Spacer(Modifier.height(10.dp))
        Text("Not recorded: what you type in other programs, the screen, files, or programs that are not in front.", fontSize = 13.sp, color = p.ink2)
        Text("Nothing is sent anywhere, with two exceptions: what you share with your phone through the folder you choose, and updating, when you press Check for a new version or Install now.", fontSize = 13.sp, color = p.ink2)
        Spacer(Modifier.height(10.dp))
        Text("Kept in this folder on this computer:", fontSize = 13.sp, color = p.ink)
        SelectionContainer { Text(folder, fontSize = 13.sp, color = p.ink, modifier = Modifier.testTag("data-folder")) }
        Spacer(Modifier.height(16.dp))
        DeleteDays(onErase, today)
    }
}

@Composable
private fun DeleteDays(onErase: suspend (LocalDate, LocalDate) -> Int, today: () -> LocalDate) {
    val p = LocalPaper.current
    val scope = rememberCoroutineScope()
    var first by remember { mutableStateOf("") }
    var last by remember { mutableStateOf("") }
    // The dates waiting for a second press.
    var asked by remember { mutableStateOf<Pair<LocalDate, LocalDate>?>(null) }
    var said by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun change(set: () -> Unit) {
        set()
        asked = null
        said = null
    }

    Text("Delete records", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = p.ink)
    Text("Write dates as ${today()}. Both days are included.", fontSize = 12.sp, color = p.ink2)
    Spacer(Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("From", fontSize = 13.sp, color = p.ink)
        Field(first, "erase-from") { change { first = it } }
        Text("to", fontSize = 13.sp, color = p.ink)
        Field(last, "erase-to") { change { last = it } }
        PaperButton(
            "Delete…",
            {
                val a = runCatching { LocalDate.parse(first.trim()) }.getOrNull()
                val b = runCatching { LocalDate.parse(last.trim()) }.getOrNull()
                if (a == null || b == null || a.isAfter(b) || b.isAfter(today())) {
                    asked = null
                    said = "Check the dates: the first no later than the last, and none after today."
                } else {
                    asked = a to b
                    said = null
                }
            },
            Modifier.testTag("erase-ask"),
            style = PaperButtonStyle.Ghost,
            small = true,
            enabled = !busy,
        )
    }
    asked?.let { (a, b) ->
        Spacer(Modifier.height(8.dp))
        Text("Delete everything recorded from $a to $b? This cannot be undone.", fontSize = 13.sp, color = p.bad, modifier = Modifier.testTag("erase-question"))
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperButton(
                "Yes, delete",
                {
                    asked = null
                    busy = true
                    scope.launch {
                        said = try {
                            PrivacyText.deleted(onErase(a, b))
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            "Could not delete: ${e.message ?: e.javaClass.simpleName}."
                        }
                        busy = false
                    }
                },
                Modifier.testTag("erase-yes"),
                style = PaperButtonStyle.Danger,
                small = true,
            )
            PaperButton("Keep them", { asked = null }, Modifier.testTag("erase-no"), style = PaperButtonStyle.Ghost, small = true)
        }
    }
    said?.let {
        Spacer(Modifier.height(8.dp))
        Text(it, fontSize = 13.sp, color = p.ink, modifier = Modifier.testTag("erase-result"))
    }
}

@Composable
private fun Field(value: String, tag: String, onChange: (String) -> Unit) {
    val p = LocalPaper.current
    Box(Modifier.width(116.dp).background(p.bg, Wobble.Small).border(1.5.dp, p.pen, Wobble.Small).padding(horizontal = 10.dp, vertical = 8.dp)) {
        BasicTextField(value, onChange, singleLine = true, textStyle = TextStyle(color = p.ink, fontSize = 14.sp), cursorBrush = SolidColor(p.ink), modifier = Modifier.testTag(tag))
    }
}

object PrivacyText {
    fun recorded(recordTitles: Boolean): List<String> = listOf(
        "What you type into Your log, To-dos, Notes, Habits and Food. Delete records leaves these; delete them one by one.",
        if (recordTitles) "The program in front, its window title, and from when to when." else "The program in front, and from when to when. Window titles are switched off.",
        if (recordTitles) "With the Brave extension: the website, and the page and title if the extension is set to send them." else "With the Brave extension: the website only.",
        "Changes you make on Timeline, your category choices and these settings.",
        "Focus sessions: when the timer ran and the label you gave it.",
        "With sync on, what your phone sends: apps, places, trips, calls, sleep, steps and charging. Your phone also gets this computer's programs, websites, window titles and focus sessions. Delete records removes them from both.",
    )

    fun deleted(count: Int): String = when (count) {
        0 -> "Nothing was recorded in those days."
        1 -> "Deleted 1 record."
        else -> "Deleted $count records."
    }
}
