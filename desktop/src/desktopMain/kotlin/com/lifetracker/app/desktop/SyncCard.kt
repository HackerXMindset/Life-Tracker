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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.sync.HabitFolderSync
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import java.io.File
import javax.swing.JFileChooser

/** Asks for a folder with the system's own chooser; null when it is closed without one. */
internal fun pickFolder(title: String = "Choose the folder Syncthing shares"): String? {
    val chooser = JFileChooser().apply {
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        dialogTitle = title
    }
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile.absolutePath else null
}

/** The shared folder that carries everything between this PC and the phone. Off until a folder is chosen. */
@Composable
internal fun SyncCard(
    folder: String,
    status: String?,
    dataFolder: String,
    onFolder: (String) -> Unit,
    onSyncNow: () -> Unit,
    modifier: Modifier = Modifier,
    pick: () -> String? = { pickFolder() },
) {
    val p = LocalPaper.current
    var problem by remember { mutableStateOf<String?>(null) }
    PaperCard(modifier) {
        Text("Sync with your phone", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        Spacer(Modifier.height(4.dp))
        Text(
            "Share one empty folder between this PC and your phone with Syncthing, then choose it here. On the phone: Habits settings, " +
                "choose the same folder under \"Send your changes to Streak\" and turn on \"Send automatically\" (habits and notes). " +
                "Then in Backup, turn on \"Sync with Kairos on your PC\" (Timeline, to-dos, food and money, and what each device records: the phone's apps, places, calls and sleep, and this computer's programs, websites and focus sessions, and your water, fasting, weight goal and money settings).",
            fontSize = 13.sp, color = p.ink2,
        )
        Spacer(Modifier.height(10.dp))
        Text(if (folder.isBlank()) "Off. No folder chosen." else folder, fontSize = 13.sp, color = p.ink, modifier = Modifier.testTag("sync-folder"))
        status?.let { Text(it, fontSize = 12.sp, color = p.ink2, modifier = Modifier.testTag("sync-status")) }
        problem?.let { Text(it, fontSize = 13.sp, color = p.bad, modifier = Modifier.testTag("sync-problem")) }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperButton(
                if (folder.isBlank()) "Choose folder" else "Change folder",
                {
                    val chosen = pick()
                    if (chosen != null) {
                        problem = HabitFolderSync.problem(File(chosen), File(dataFolder))
                        if (problem == null) onFolder(chosen)
                    }
                },
                Modifier.testTag("sync-choose"), small = true,
            )
            if (folder.isNotBlank()) {
                PaperButton("Sync now", onSyncNow, Modifier.testTag("sync-now"), style = PaperButtonStyle.Ghost, small = true)
                PaperButton("Stop syncing", { problem = null; onFolder("") }, Modifier.testTag("sync-stop"), style = PaperButtonStyle.Ghost, small = true)
            }
        }
    }
}
