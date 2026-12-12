package com.lifetracker.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.data.AiProvider
import com.lifetracker.app.data.FoodAiSettings
import com.lifetracker.app.data.TravelAiSettings
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperField
import com.lifetracker.app.ui.theme.PaperPill
import com.lifetracker.app.ui.theme.PaperSegmented

@Composable
fun TravelModeAiSettingsCard() {
    val context = LocalContext.current
    val paper = LocalPaper.current
    var enabled by remember { mutableStateOf(TravelAiSettings.enabled(context)) }
    var separate by remember { mutableStateOf(TravelAiSettings.separate(context)) }
    var provider by remember { mutableStateOf(TravelAiSettings.provider(context)) }
    var key by remember { mutableStateOf(if (separate) TravelAiSettings.key(context) else "") }
    var model by remember { mutableStateOf(if (separate) TravelAiSettings.model(context) else FoodAiSettings.modelList(FoodAiSettings.defaultModel(provider)).firstOrNull().orEmpty()) }
    var saved by remember { mutableStateOf(false) }
    PaperCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp, shadow = false) {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text("Travel Mode AI", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = paper.ink)
            Text("Enable the “Guess how I travelled with AI” button on each trip. AI runs only when you press it.", fontSize = 12.sp, color = paper.ink2)
            PaperPill("Enable AI travel guessing", enabled, { enabled = !enabled; saved = false })
            Text("API key", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = paper.ink)
            PaperSegmented(options = listOf("Use Food/Kairos key", "Use a separate key"), selected = if (separate) 1 else 0, onSelect = { separate = it == 1; saved = false })
            if (separate) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AiProvider.entries.forEach { who -> PaperPill(who.label, who == provider, { provider = who; saved = false }) }
                }
                PaperField(key, { key = it; saved = false }, "Travel AI API key", singleLine = true)
                PaperField(model, { model = it; saved = false }, "Travel AI model", singleLine = true, placeholder = FoodAiSettings.modelList(FoodAiSettings.defaultModel(provider)).firstOrNull().orEmpty())
            } else {
                Text("Uses the currently selected Food/Kairos provider, API key and quick model.", fontSize = 12.sp, color = paper.ink2)
            }
            PaperButton(if (saved) "Saved" else "Save Travel AI settings", {
                TravelAiSettings.save(context, enabled, separate, provider, key, model); saved = true
            }, modifier = Modifier.fillMaxWidth(), style = PaperButtonStyle.Ghost)
            Text("A summary of the trip and movement signals is sent to the selected provider. Raw GPS coordinates are not sent. Keys stay on this phone.", fontSize = 11.5.sp, color = paper.ink2)
        }
    }
}
