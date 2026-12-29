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
import com.lifetracker.app.sync.PhoneBackup
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import java.io.File
import javax.swing.JFileChooser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A backup file to open, or null when the chooser is closed without one. */
internal fun pickBackup(): File? {
    val chooser = JFileChooser().apply { dialogTitle = "Choose a backup from the phone" }
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
}

/** Opening the phone's backup here, and saving one the phone can restore. */
@Composable
internal fun BackupCard(
    backup: PhoneBackup,
    modifier: Modifier = Modifier,
    pickFile: () -> File? = ::pickBackup,
    pickTarget: () -> String? = { pickFolder("Choose where to save the backup") },
) {
    val p = LocalPaper.current
    val scope = rememberCoroutineScope()
    var said by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var base by remember { mutableStateOf(backup.baseDate()) }

    fun start(work: suspend () -> String) {
        busy = true
        said = "Working…"
        scope.launch {
            said = try {
                withContext(Dispatchers.IO) { work() }
            } catch (e: IllegalArgumentException) {
                e.message ?: "That did not work."
            } catch (e: Exception) {
                "That did not work: ${e.message ?: e.javaClass.simpleName}"
            }
            base = backup.baseDate()
            busy = false
        }
    }

    PaperCard(modifier) {
        Text("Phone backup", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
        Spacer(Modifier.height(4.dp))
        Text(
            "Opening a backup adds it to what is here; a copy of this PC's data is kept first. To take your changes back to the phone: " +
                "make a new backup on the phone, open it here, save one, then restore that file on the phone. Restoring replaces " +
                "the phone's data, so anything added on the phone after that backup is lost.",
            fontSize = 13.sp, color = p.ink2,
        )
        base?.let { Text("Last backup opened: made ${it.take(16).replace('T', ' ')}", fontSize = 12.sp, color = p.ink2) }
        said?.let { Text(it, fontSize = 13.sp, color = p.ink, modifier = Modifier.testTag("backup-said")) }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperButton(
                "Open a phone backup",
                { pickFile()?.let { file -> start { backup.open(file).describe() } } },
                Modifier.testTag("backup-open"), small = true, enabled = !busy,
            )
            PaperButton(
                "Save one for the phone",
                { pickTarget()?.let { folder -> start { "Saved ${backup.save(File(folder)).name}." } } },
                Modifier.testTag("backup-save"), style = PaperButtonStyle.Ghost, small = true, enabled = !busy && base != null,
            )
        }
    }
}
