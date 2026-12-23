package com.lifetracker.app.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.browser.BrowserLink
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperToggle

/** What the Settings page needs to show and change "Start with Windows". */
data class AutostartState(val on: Boolean = false, val error: String? = null)

/** The browser connection: whether it is listening, the pairing code to paste into the extension, and the last site seen. */
@Composable
fun BrowserSettingsCard(state: BrowserLink.State, onRenewCode: () -> Unit, modifier: Modifier = Modifier, now: () -> Long = System::currentTimeMillis) {
    val p = LocalPaper.current
    val clipboard = LocalClipboardManager.current
    PaperCard(modifier) {
        Text("Browser", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        Spacer(Modifier.height(4.dp))
        Text(
            "The Kairos extension for Brave tells this app which website is in front. It can only reach this computer. Paste the code below into the extension's settings.",
            fontSize = 13.sp, color = p.ink2,
        )
        Spacer(Modifier.height(12.dp))
        Text(BrowserText.listeningLine(state), fontSize = 14.sp, color = if (state.listening) p.ink else p.bad, modifier = Modifier.testTag("browser-status"))
        Spacer(Modifier.height(8.dp))
        Text("Pairing code", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = p.ink)
        SelectionContainer { Text(state.code, fontSize = 14.sp, color = p.ink, modifier = Modifier.testTag("pairing-code")) }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperButton("Copy", onClick = { clipboard.setText(AnnotatedString(state.code)) }, small = true, modifier = Modifier.testTag("copy-code"), enabled = state.code.isNotEmpty())
            PaperButton("New code", onClick = onRenewCode, style = PaperButtonStyle.Ghost, small = true, modifier = Modifier.testTag("renew-code"))
        }
        Spacer(Modifier.height(10.dp))
        Text(BrowserText.lastSiteLine(state, now()), fontSize = 13.sp, color = p.ink2, modifier = Modifier.testTag("browser-last"))
        state.saveError?.let {
            Spacer(Modifier.height(6.dp))
            Text("Could not save: $it", fontSize = 13.sp, color = p.bad)
        }
    }
}

/** Where the extension this app ships is, so the browser can load it once and then update with the app. */
@Composable
fun ExtensionCard(folder: String, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPaper.current
    val clipboard = LocalClipboardManager.current
    PaperCard(modifier) {
        Text("Extension updates", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        Spacer(Modifier.height(4.dp))
        Text(
            "Kairos keeps the extension in this folder. Load it once (brave://extensions, Developer mode, Load unpacked) and remove any copy loaded from somewhere else. After that it updates itself when Kairos updates.",
            fontSize = 13.sp, color = p.ink2,
        )
        Spacer(Modifier.height(10.dp))
        SelectionContainer { Text(folder, fontSize = 13.sp, color = p.ink, modifier = Modifier.testTag("extension-folder")) }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperButton("Open folder", onClick = onOpen, small = true, modifier = Modifier.testTag("open-extension-folder"))
            PaperButton("Copy path", onClick = { clipboard.setText(AnnotatedString(folder)) }, style = PaperButtonStyle.Ghost, small = true, modifier = Modifier.testTag("copy-extension-folder"))
        }
    }
}

@Composable
fun AutostartCard(state: AutostartState, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPaper.current
    PaperCard(modifier) {
        Text("Start with Windows", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        Spacer(Modifier.height(4.dp))
        Text("Kairos starts hidden in the tray when you sign in, so tracking has no gaps. You can also switch it off in Task Manager, Startup.", fontSize = 13.sp, color = p.ink2)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Start Kairos when I sign in", fontSize = 14.sp, color = p.ink, modifier = Modifier.weight(1f))
            PaperToggle(state.on, onChange, Modifier.testTag("toggle-autostart"))
        }
        state.error?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, fontSize = 13.sp, color = p.bad, modifier = Modifier.testTag("autostart-error"))
        }
    }
}

/** The words for the browser connection, apart from the screen so they can be tested. */
object BrowserText {
    fun listeningLine(s: BrowserLink.State): String =
        if (s.listening) "Listening on 127.0.0.1, port ${s.port}." else "Not listening: port ${s.port} is used by another program. Close it and restart Kairos."

    fun lastSiteLine(s: BrowserLink.State, nowMs: Long): String {
        val beat = s.lastBeatMs ?: return "No website seen yet. Install the extension (docs/brave-extension-install.md) and paste the code."
        val seconds = ((nowMs - beat) / 1000).coerceAtLeast(0)
        val ago = if (seconds < 90) "$seconds s ago" else "${seconds / 60} min ago"
        return "Last message $ago" + (s.currentSite?.let { ", now on $it" } ?: "") + "."
    }
}
