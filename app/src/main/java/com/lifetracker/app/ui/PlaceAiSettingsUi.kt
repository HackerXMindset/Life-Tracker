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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.data.AiProvider
import com.lifetracker.app.data.FoodAiSettings
import com.lifetracker.app.data.PlaceAiSettings
import com.lifetracker.app.data.PlacesSettings
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperField
import com.lifetracker.app.ui.theme.PaperPill
import com.lifetracker.app.ui.theme.PaperSegmented

/** Two ways to suggest names for a spot: without AI (plain order) or with AI (a model of your choice orders the real places found). */
@Composable
fun PlaceAiSettingsBlock() {
    val context = LocalContext.current
    val paper = LocalPaper.current
    var enabled by remember { mutableStateOf(PlaceAiSettings.enabled(context)) }
    var separate by remember { mutableStateOf(PlaceAiSettings.separate(context)) }
    var provider by remember { mutableStateOf(PlaceAiSettings.provider(context)) }
    var key by remember { mutableStateOf(if (PlaceAiSettings.separate(context)) PlaceAiSettings.key(context) else "") }
    var model by remember { mutableStateOf(PlaceAiSettings.chosenModel(context)) }
    var picking by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf(PlaceAiSettings.note(context)) }
    val sharedProvider = FoodAiSettings.provider(context)
    val shownProvider = if (separate) provider else sharedProvider
    val defaultModel = if (separate) FoodAiSettings.defaultModel(provider) else FoodAiSettings.modelList(FoodAiSettings.model(context)).firstOrNull().orEmpty()
    fun commit(clear: Boolean) {
        PlaceAiSettings.save(context, enabled, separate, provider, key, model)
        // Names found before were put in the old order; look the spots up again.
        if (clear) PlacesSettings(context).clearSuggestions()
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("How suggestions are chosen:", fontSize = 12.sp, color = paper.ink2)
        PaperSegmented(
            options = listOf("Without AI", "With AI"),
            selected = if (enabled) 1 else 0,
            onSelect = { enabled = it == 1; commit(true) },
        )
        if (!enabled) {
            Text("Plain: your own names first, then the nearest places, then the street address. Nothing is sent to an AI.", fontSize = 12.sp, color = paper.ink2)
        } else {
            Text(
                "An AI model puts the real places found near the spot (from Google or OpenStreetMap) in the order you most likely visited them, using the time " +
                    "of day, the weekday and how long you stayed. It can only choose from those places; it cannot invent or rename one. Sent to the provider: the " +
                    "names and distances of those nearby places and your visit times. Not sent: coordinates, your own places or any other data. Used only when a " +
                    "stop has two or more places to choose from; if the AI fails the plain order is kept.",
                fontSize = 12.sp,
                color = paper.ink2,
            )
            PaperSegmented(
                options = listOf("Use the Food/Kairos key", "Use a separate key"),
                selected = if (separate) 1 else 0,
                onSelect = { separate = it == 1; commit(false) },
            )
            if (separate) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AiProvider.entries.forEach { who -> PaperPill(who.label, who == provider, { provider = who; commit(false) }) }
                }
                PaperField(key, { key = it; commit(false) }, "Place AI API key", singleLine = true)
            } else {
                Text("Uses the provider and API key chosen in AI settings (" + sharedProvider.label + ").", fontSize = 12.sp, color = paper.ink2)
            }
            PaperField(model, { model = it; commit(false) }, "Model", singleLine = true, placeholder = defaultModel)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaperButton("Pick from the provider's list", { picking = true }, style = PaperButtonStyle.Ghost, small = true)
                if (model.isNotBlank()) PaperButton("Use the default", { model = ""; commit(false) }, style = PaperButtonStyle.Ghost, small = true)
            }
            Text(
                "Model in use: " + (model.trim().ifEmpty { defaultModel }.ifEmpty { "none yet" }) +
                    (if (!PlaceAiSettings.active(context)) ". No key yet, so the plain order is used." else ""),
                fontSize = 12.sp, color = paper.ink,
            )
            if (note.isNotEmpty()) Text(note, fontSize = 12.sp, color = paper.ink2)
        }
    }
    if (picking) {
        val pickKey = if (separate) key else FoodAiSettings.keys(context, sharedProvider, com.lifetracker.app.data.KeyUse.ASSISTANT).firstOrNull()?.key.orEmpty()
        if (shownProvider == AiProvider.OPENROUTER) {
            OpenRouterModelsDialog(
                onPick = { id -> model = id; commit(false); picking = false; note = "" },
                onDismiss = { picking = false },
            )
        } else {
            ModelListDialog(
                provider = shownProvider,
                base = FoodAiSettings.baseUrl(context, shownProvider),
                key = pickKey,
                onPick = { id -> model = id; commit(false); picking = false; note = "" },
                onDismiss = { picking = false },
            )
        }
    }
}
