package com.lifetracker.app.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.data.AiProvider
import com.lifetracker.app.data.FoodLibraryData
import com.lifetracker.app.data.FoodSource
import com.lifetracker.app.data.PhotoAiException
import com.lifetracker.app.data.PhotoFood
import com.lifetracker.app.data.atGrams
import com.lifetracker.app.food.AiReading
import com.lifetracker.app.food.AiSetup
import com.lifetracker.app.food.FoodAi
import com.lifetracker.app.food.FoodBoard
import com.lifetracker.app.food.FoodPhoto
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperPill
import com.lifetracker.app.ui.theme.Wobble
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun round(value: Double) = Math.round(value).toString()

/** Say what you ate, or choose a photo; check what the AI made of it; then add it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DescribeFoodForm(
    board: FoodBoard,
    ai: FoodAi,
    library: FoodLibraryData?,
    pickPhoto: () -> File?,
    add: (PhotoFood, String, Double, String) -> Unit,
) {
    val p = LocalPaper.current
    val scope = rememberCoroutineScope()
    var setup by remember(ai) { mutableStateOf(ai.store.load()) }
    var showKeys by remember(ai) { mutableStateOf(setup.keys.values.all { it.isEmpty() }) }
    var words by remember { mutableStateOf("") }
    var photo by remember { mutableStateOf<File?>(null) }
    var label by remember { mutableStateOf(false) }
    var strong by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var said by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf<Pair<AiReading, String>?>(null) }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Field(words, "ai-words", 360.dp) { words = it }
        PaperPill("AI keys", showKeys, { showKeys = !showKeys }, Modifier.testTag("ai-keys"))
    }
    Text("For example: 2 rotis, a katori of dal and a glass of milk.", fontSize = 12.sp, color = p.ink2)
    Spacer(Modifier.height(6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PaperButton("Choose photo", { pickPhoto()?.let { photo = it; reading = null } }, Modifier.testTag("ai-photo"), style = PaperButtonStyle.Ghost, small = true)
        photo?.let { file ->
            PaperPill("Nutrition label", label, { label = !label })
            PaperButton("Remove ${file.name}", { photo = null; label = false }, style = PaperButtonStyle.Ghost, small = true)
        }
        PaperPill("Stronger model", strong, { strong = !strong })
        PaperButton(
            "Read it",
            {
                val (text, file, isLabel) = Triple(words, photo, label)
                val useStrong = strong
                busy = true
                said = null
                reading = null
                scope.launch {
                    try {
                        val jpeg = file?.let { withContext(Dispatchers.IO) { FoodPhoto.jpeg(it) } }
                        val got = ai.read(text, jpeg, isLabel, useStrong, library!!, board.recentMeals())
                        val kind = when {
                            isLabel && jpeg != null -> FoodSource.LABEL
                            got.food.fromDatabase -> FoodSource.DATABASE
                            jpeg == null -> FoodSource.TEXT
                            else -> FoodSource.PHOTO
                        }
                        reading = got to kind
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: PhotoAiException) {
                        said = e.message
                    } catch (e: Exception) {
                        said = "That did not work (${e.javaClass.simpleName}). Try again."
                    } finally {
                        busy = false
                    }
                }
            },
            Modifier.testTag("ai-read"), small = true, enabled = !busy && library != null && (words.isNotBlank() || photo != null),
        )
    }
    val company = setup.provider.company
    Text("Your words and photo go to $company with your key. A free key may let the company learn from them.", fontSize = 12.sp, color = p.ink2)
    if (busy) Text("Reading…", fontSize = 13.sp, color = p.ink)
    said?.let { Text(it, fontSize = 13.sp, color = p.bad, modifier = Modifier.testTag("ai-said")) }

    reading?.let { (got, kind) ->
        Spacer(Modifier.height(10.dp))
        Result(got, kind, { reading = null }) { food, name, grams ->
            reading = null
            words = ""
            photo = null
            label = false
            add(food, name, grams, kind)
        }
    }

    if (showKeys) {
        Spacer(Modifier.height(12.dp))
        KeysForm(ai, setup) { changed ->
            try {
                ai.save(changed)
                setup = changed
                said = null
            } catch (e: Exception) {
                said = "Windows could not save the keys (${e.javaClass.simpleName})."
            }
        }
    }
}

/** What the AI made of it, with where each number came from. */
@Composable
private fun Result(got: AiReading, kind: String, discard: () -> Unit, add: (PhotoFood, String, Double) -> Unit) {
    val p = LocalPaper.current
    var name by remember(got) { mutableStateOf(got.food.name) }
    var grams by remember(got) { mutableStateOf(amount(got.food.servingGrams)) }
    val number = grams.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it.isFinite() }
    val shown = got.food.atGrams(number ?: got.food.servingGrams)
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(name, "ai-name", 280.dp) { name = it }
            Field(grams, "ai-grams", 80.dp) { grams = it }
            Text("g", fontSize = 13.sp, color = p.ink)
        }
        Text(
            "${round(shown.kcal)} kcal  ·  protein ${round(shown.protein)} g  ·  carbs ${round(shown.carbs)} g  ·  fat ${round(shown.fat)} g",
            fontSize = 14.sp, fontWeight = FontWeight.Bold, color = p.ink, modifier = Modifier.testTag("ai-kcal"),
        )
        shown.items.forEach { item ->
            Text(
                "${item.label()}  ·  ${round(item.kcal)} kcal  ·  ${if (item.fromDb) "food database" else "AI estimate"}",
                fontSize = 12.sp, color = p.ink2,
            )
        }
        Text(
            when (kind) {
                FoodSource.DATABASE -> "Calories are from the food database. The AI chose the foods and amounts."
                FoodSource.LABEL -> "Read from the pack label. Check it against the pack."
                else -> "Some or all of this is the AI's own estimate. Check it before adding."
            },
            fontSize = 12.sp, color = p.ink2, modifier = Modifier.testTag("ai-source"),
        )
        if (got.food.weightGuessed) Text("No weight came back, so 100 g is assumed.", fontSize = 12.sp, color = p.bad)
        Text("Read by ${got.model}", fontSize = 11.sp, color = p.ink2)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperButton("Add", { number?.let { add(got.food, name, it) } }, Modifier.testTag("ai-add"), small = true, enabled = number != null)
            PaperButton("Discard", discard, style = PaperButtonStyle.Ghost, small = true)
        }
    }
}

/** A text box that shows dots, for keys. */
@Composable
private fun SecretField(value: String, tag: String, onChange: (String) -> Unit) {
    val p = LocalPaper.current
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        textStyle = TextStyle(fontSize = 13.sp, color = p.ink),
        cursorBrush = SolidColor(p.ink),
        modifier = Modifier.width(300.dp).clip(Wobble.Small).background(p.surface2).border(1.dp, p.ink2, Wobble.Small)
            .padding(horizontal = 10.dp, vertical = 8.dp).testTag(tag),
    )
}

/** Which provider reads your food, its keys and its model names. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeysForm(ai: FoodAi, setup: AiSetup, save: (AiSetup) -> Unit) {
    val p = LocalPaper.current
    val scope = rememberCoroutineScope()
    val provider = setup.provider
    var typed by remember(provider) { mutableStateOf("") }
    var checked by remember(provider) { mutableStateOf<String?>(null) }
    var testing by remember(provider) { mutableStateOf(false) }
    Text("Your AI keys", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = p.ink)
    Text("Kept on this PC, encrypted by Windows for your account.", fontSize = 12.sp, color = p.ink2)
    Spacer(Modifier.height(6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        AiProvider.entries.forEach { one -> PaperPill(one.label, one == provider, { save(setup.copy(provider = one)) }, Modifier.testTag("ai-provider-${one.key}")) }
    }
    if (provider.keyUrl.isNotEmpty()) Text("Get a key at ${provider.keyUrl}", fontSize = 12.sp, color = p.ink2)
    Spacer(Modifier.height(6.dp))
    setup.keysOf(provider).forEachIndexed { i, key ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Only the end of a key is ever shown, and only of a long one.
            Text("Key ${i + 1}  ····" + if (key.length >= 12) key.takeLast(4) else "", fontSize = 13.sp, color = p.ink)
            PaperButton("Remove", { save(setup.withoutKey(provider, key)) }, style = PaperButtonStyle.Ghost, small = true)
        }
    }
    FormRow("Key") {
        SecretField(typed, "ai-key") { typed = it; checked = null }
        PaperButton(
            "Add key",
            {
                val changed = setup.withKey(provider, typed)
                if (changed == null) {
                    checked = "That does not look like a key: it has spaces or odd characters."
                } else {
                    typed = ""
                    save(changed)
                }
            },
            Modifier.testTag("ai-key-add"), small = true, enabled = typed.isNotBlank(),
        )
    }
    if (provider.custom) {
        FormRow("Address") { Field(setup.customBase, "ai-base", 300.dp) { save(setup.copy(customBase = it.trim())) } }
    }
    FormRow("Quick model") { Field(setup.quick[provider].orEmpty(), "ai-quick", 300.dp) { save(setup.copy(quick = setup.quick + (provider to it))) } }
    FormRow("Stronger") { Field(setup.strong[provider].orEmpty(), "ai-strong", 300.dp) { save(setup.copy(strong = setup.strong + (provider to it))) } }
    Text("Leave a model empty to use: ${provider.quick.ifEmpty { "type one" }} / ${provider.strong.ifEmpty { "type one" }}", fontSize = 12.sp, color = p.ink2)
    Spacer(Modifier.height(6.dp))
    PaperButton(
        "Test key",
        {
            testing = true
            checked = null
            scope.launch {
                checked = ai.test(provider).message
                testing = false
            }
        },
        Modifier.testTag("ai-test"), small = true, style = PaperButtonStyle.Ghost, enabled = !testing && setup.keysOf(provider).isNotEmpty(),
    )
    if (testing) Text("Testing…", fontSize = 12.sp, color = p.ink2)
    checked?.let { Text(it, fontSize = 12.sp, color = p.ink, modifier = Modifier.testTag("ai-checked")) }
}
