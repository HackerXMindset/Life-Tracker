package com.lifetracker.app.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.tracking.IgnoreList
import com.lifetracker.app.tracking.TrackerService
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperToggle
import com.lifetracker.app.ui.theme.Wobble

/** "Right now": what the tracker is counting at this moment. */
@Composable
fun RightNowCard(state: TrackerService.State, modifier: Modifier = Modifier, site: String? = null) {
    val p = LocalPaper.current
    PaperCard(modifier) {
        Text("Right now", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        Spacer(Modifier.height(6.dp))
        Text(TrackingText.nowLine(state), fontSize = 14.sp, color = p.ink, modifier = Modifier.testTag("now-line"))
        if (site != null && !state.paused) {
            Spacer(Modifier.height(4.dp))
            Text("Website: $site", fontSize = 14.sp, color = p.ink, modifier = Modifier.testTag("site-line"))
        }
        state.saveError?.let {
            Spacer(Modifier.height(6.dp))
            Text("Could not save: $it", fontSize = 13.sp, color = p.bad, modifier = Modifier.testTag("save-error"))
        }
    }
}

/** The switch, the titles choice and the list of programs to leave out. */
@Composable
fun TrackingSettingsCard(prefs: DesktopPrefs, onPrefs: (DesktopPrefs) -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPaper.current
    var draft by remember { mutableStateOf("") }
    fun add() {
        val name = draft.trim()
        if (name.isNotEmpty() && prefs.ignoredPrograms.none { IgnoreList.normalize(it) == IgnoreList.normalize(name) }) {
            onPrefs(prefs.copy(ignoredPrograms = prefs.ignoredPrograms + name))
        }
        draft = ""
    }
    PaperCard(modifier) {
        Text("Tracking programs", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        Spacer(Modifier.height(4.dp))
        Text("Kairos notes which program is in front, and for how long. Nothing leaves this computer.", fontSize = 13.sp, color = p.ink2)
        Spacer(Modifier.height(12.dp))
        SwitchRow("Pause tracking", prefs.trackingPaused, "toggle-pause") { onPrefs(prefs.copy(trackingPaused = it)) }
        Spacer(Modifier.height(8.dp))
        SwitchRow("Keep window titles", prefs.recordTitles, "toggle-titles") { onPrefs(prefs.copy(recordTitles = it)) }
        Text("Titles can name files and pages. Off: only the program is kept.", fontSize = 12.sp, color = p.ink2)
        Spacer(Modifier.height(8.dp))
        SwitchRow("Count videos you watch without touching anything", prefs.countVideos, "toggle-videos") { onPrefs(prefs.copy(countVideos = it)) }
        Text("While Brave is in front and its tab plays sound (music counts too). Needs the extension.", fontSize = 12.sp, color = p.ink2)
        Spacer(Modifier.height(16.dp))
        Text("Programs never recorded", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = p.ink)
        Text("For example a password manager: KeePass.exe", fontSize = 12.sp, color = p.ink2)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.weight(1f).height(40.dp).background(p.bg, Wobble.Small).border(1.5.dp, p.pen, Wobble.Small).padding(horizontal = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    textStyle = TextStyle(color = p.ink, fontSize = 14.sp),
                    cursorBrush = SolidColor(p.ink),
                    modifier = Modifier.fillMaxWidth().testTag("ignore-input"),
                )
            }
            PaperButton("Add", onClick = ::add, small = true, modifier = Modifier.testTag("ignore-add"))
        }
        prefs.ignoredPrograms.forEach { name ->
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(name, fontSize = 14.sp, color = p.ink, modifier = Modifier.weight(1f).testTag("ignored-$name"))
                PaperButton(
                    "Remove",
                    onClick = { onPrefs(prefs.copy(ignoredPrograms = prefs.ignoredPrograms - name)) },
                    style = PaperButtonStyle.Ghost,
                    small = true,
                    modifier = Modifier.testTag("ignore-remove-$name"),
                )
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    val p = LocalPaper.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontSize = 14.sp, color = p.ink, modifier = Modifier.weight(1f))
        PaperToggle(checked, onChange, Modifier.testTag(tag))
    }
}

/** The words for the tracker's state. Kept apart from the screen so they can be tested. */
object TrackingText {
    fun nowLine(state: TrackerService.State): String {
        if (state.paused) return "Tracking is paused."
        val now = state.now ?: return "Nothing is being counted right now (idle, locked, or no window in front)."
        val name = now.process.removeSuffix(".exe").removeSuffix(".EXE")
        return "$name for ${duration(now.durationMs)}"
    }

    fun duration(ms: Long): String {
        val s = ms / 1000
        return when {
            s < 60 -> "less than a minute"
            s < 3600 -> "${s / 60} min"
            else -> "${s / 3600} h ${(s % 3600) / 60} min"
        }
    }
}
