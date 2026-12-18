package com.lifetracker.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.PermissionController
import com.lifetracker.app.data.HcWriteBack
import com.lifetracker.app.ui.theme.LocalPaper
import kotlinx.coroutines.launch

/** The switch that sends meals, water and weight back to Health Connect (see [HcWriteBack]). */
@Composable
fun HealthWriteBackCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ink2 = LocalPaper.current.ink2
    var on by remember { mutableStateOf(HcWriteBack.enabled(context)) }
    var sent by remember { mutableIntStateOf(HcWriteBack.sentCount(context)) }
    var error by remember { mutableStateOf(HcWriteBack.lastError(context)) }
    var denied by remember { mutableStateOf(false) }

    fun refresh() {
        sent = HcWriteBack.sentCount(context)
        error = HcWriteBack.lastError(context)
    }

    fun start() {
        HcWriteBack.setEnabled(context, true)
        on = true
        scope.launch { HcWriteBack.run(context); refresh() }
    }

    val ask = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
        if (granted.containsAll(HcWriteBack.PERMISSIONS)) {
            denied = false
            start()
        } else {
            denied = true
        }
    }
    LaunchedEffect(on) { if (on) refresh() }

    Column {
        SetCard {
            ToggleRow(
                label = "Send meals, water and weight to Health Connect",
                checked = on,
                onChange = { want ->
                    if (!want) {
                        HcWriteBack.setEnabled(context, false)
                        on = false
                    } else {
                        scope.launch {
                            if (HcWriteBack.granted(context)) start() else ask.launch(HcWriteBack.PERMISSIONS)
                        }
                    }
                },
                hint = "Other apps see what you log here. Edits and deletes follow.",
                first = true,
            )
            if (on) {
                val line = if (sent == 0) "Nothing sent yet. It goes out the next time Health syncs." else "$sent records sent."
                KvRow("Status", line)
            }
        }
        if (denied) {
            Text(
                "Health Connect did not allow it. Switch it on again and tick Nutrition, Hydration and Weight.",
                fontSize = 12.sp, color = ink2, modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (on && error.isNotEmpty()) {
            Text("Last problem: $error. The rest is sent next time.", fontSize = 12.sp, color = ink2, modifier = Modifier.padding(top = 6.dp))
        }
        Text(
            "Walks and runs recorded by the phone are not sent; your band already records them. Switching this off leaves what was sent in Health Connect.",
            fontSize = 12.sp, color = ink2, modifier = Modifier.padding(top = 6.dp),
        )
    }
}
