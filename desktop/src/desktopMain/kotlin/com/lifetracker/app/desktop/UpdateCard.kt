package com.lifetracker.app.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import com.lifetracker.app.ui.theme.PaperToggle
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.update.UpdateCheck
import com.lifetracker.app.update.Updater
import java.net.URI
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "Updates" in Settings: a button that looks, and a link when there is something newer. */
@Composable
fun UpdateCard(
    modifier: Modifier = Modifier,
    check: () -> UpdateCheck.Result = { UpdateCheck.check(AppInfo.VERSION) },
    open: (String) -> Boolean = ::openInBrowser,
    install: (UpdateCheck.Setup) -> Unit = Updater::install,
    io: CoroutineDispatcher = Dispatchers.IO,
    daily: Boolean = true,
    onDaily: (Boolean) -> Unit = {},
) {
    val p = LocalPaper.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<UpdateCheck.Result?>(null) }
    var openFailed by remember { mutableStateOf(false) }
    var installing by remember { mutableStateOf(false) }
    var installSaid by remember { mutableStateOf<String?>(null) }
    PaperCard(modifier) {
        Text("Updates", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        Spacer(Modifier.height(4.dp))
        Text("You have ${AppInfo.VERSION}. Looking asks GitHub which version is newest and sends nothing about you. Nothing installs until you press Install now.", fontSize = 13.sp, color = p.ink2)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Look once a day and tell me", fontSize = 14.sp, color = p.ink, modifier = Modifier.weight(1f))
            PaperToggle(daily, onDaily, Modifier.testTag("toggle-updates"))
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperButton(
                if (busy) "Looking…" else "Check for a new version",
                onClick = {
                    busy = true
                    openFailed = false
                    installSaid = null
                    scope.launch {
                        result = withContext(io) { check() }
                        busy = false
                    }
                },
                small = true,
                enabled = !busy && !installing,
                modifier = Modifier.testTag("update-check"),
            )
            if (result is UpdateCheck.Result.Newer || result is UpdateCheck.Result.NoOwnVersion) {
                PaperButton("Open download page", onClick = { openFailed = !open(UpdateCheck.PAGE) }, style = PaperButtonStyle.Ghost, small = true, modifier = Modifier.testTag("update-open"))
            }
        }
        result?.let {
            Spacer(Modifier.height(8.dp))
            Text(UpdateText.line(it), fontSize = 13.sp, color = if (it is UpdateCheck.Result.Failed) p.bad else p.ink, modifier = Modifier.testTag("update-result"))
        }
        (result as? UpdateCheck.Result.Newer)?.setup?.let { setup ->
            Spacer(Modifier.height(10.dp))
            PaperButton(
                if (installing) "Downloading…" else "Install now",
                onClick = {
                    installing = true
                    installSaid = null
                    scope.launch {
                        installSaid = withContext(io) { runCatching { install(setup) } }.fold(
                            onSuccess = { "The installer is running. Kairos will close and open again." },
                            onFailure = { "Could not install: ${it.message ?: it.javaClass.simpleName}." },
                        )
                        installing = false
                    }
                },
                small = true,
                enabled = !installing,
                modifier = Modifier.testTag("update-install"),
            )
        }
        installSaid?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, fontSize = 13.sp, color = p.ink, modifier = Modifier.testTag("install-result"))
        }
        if (openFailed) Text("Could not open the browser. The page is ${UpdateCheck.PAGE}", fontSize = 12.sp, color = p.ink2)
    }
}

object UpdateText {
    fun line(result: UpdateCheck.Result): String = when (result) {
        is UpdateCheck.Result.Newer -> "Version ${result.version} is out."
        UpdateCheck.Result.UpToDate -> "You have the newest version."
        is UpdateCheck.Result.NoOwnVersion -> "The newest build is ${result.latest}. This one was run from the source code."
        is UpdateCheck.Result.Failed -> "Could not look: ${result.why}."
    }
}

private fun openInBrowser(url: String): Boolean = runCatching { java.awt.Desktop.getDesktop().browse(URI(url)) }.isSuccess
