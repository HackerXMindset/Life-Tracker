package com.lifetracker.app.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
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
    io: CoroutineDispatcher = Dispatchers.IO,
) {
    val p = LocalPaper.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<UpdateCheck.Result?>(null) }
    var openFailed by remember { mutableStateOf(false) }
    PaperCard(modifier) {
        Text("Updates", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        Spacer(Modifier.height(4.dp))
        Text("You have ${AppInfo.VERSION}. Looking asks GitHub once and sends nothing about you. Nothing installs by itself.", fontSize = 13.sp, color = p.ink2)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperButton(
                if (busy) "Looking…" else "Check for a new version",
                onClick = {
                    busy = true
                    openFailed = false
                    scope.launch {
                        result = withContext(io) { check() }
                        busy = false
                    }
                },
                small = true,
                enabled = !busy,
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
        if (openFailed) Text("Could not open the browser. The page is ${UpdateCheck.PAGE}", fontSize = 12.sp, color = p.ink2)
    }
}

object UpdateText {
    fun line(result: UpdateCheck.Result): String = when (result) {
        is UpdateCheck.Result.Newer -> "Version ${result.version} is out. Close Kairos, then run the new Setup file."
        UpdateCheck.Result.UpToDate -> "You have the newest version."
        is UpdateCheck.Result.NoOwnVersion -> "The newest build is ${result.latest}. This one was run from the source code."
        is UpdateCheck.Result.Failed -> "Could not look: ${result.why}."
    }
}

private fun openInBrowser(url: String): Boolean = runCatching { java.awt.Desktop.getDesktop().browse(URI(url)) }.isSuccess
