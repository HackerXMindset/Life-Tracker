package com.lifetracker.app.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifetracker.app.data.AiKey
import com.lifetracker.app.data.AiModels
import com.lifetracker.app.data.AiProvider
import com.lifetracker.app.data.CompareModel
import com.lifetracker.app.data.CompareSettings
import com.lifetracker.app.data.FoodAiSettings
import com.lifetracker.app.data.FoodPhotoAi
import com.lifetracker.app.data.KeyUse
import com.lifetracker.app.data.OpenRouterAi
import com.lifetracker.app.data.PhotoAiException
import com.lifetracker.app.ui.theme.LocalPaper
import com.lifetracker.app.ui.theme.PaperButton
import com.lifetracker.app.ui.theme.PaperButtonStyle
import com.lifetracker.app.ui.theme.PaperCard
import com.lifetracker.app.ui.theme.PaperDialog
import com.lifetracker.app.ui.theme.PaperField
import com.lifetracker.app.ui.theme.PaperPill
import kotlinx.coroutines.launch

/** What is typed for one provider: its keys (the pool), its two model names. */
class ProviderDraft(context: Context, val provider: AiProvider) {
    val keys = mutableStateListOf<AiKey>().apply {
        val saved = FoodAiSettings.pool(context, provider)
        addAll(if (saved.isEmpty()) listOf(AiKey("", "Key 1")) else saved)
    }
    var model by mutableStateOf(FoodAiSettings.model(context, provider))
    var strong by mutableStateOf(FoodAiSettings.strongModel(context, provider))
}

/** What is typed on the AI form, for every provider, until it is saved. */
class AiDraft(context: Context) {
    var provider by mutableStateOf(FoodAiSettings.provider(context))
    private val drafts = AiProvider.entries.associateWith { ProviderDraft(context, it) }
    var customBase by mutableStateOf(FoodAiSettings.baseUrl(context, AiProvider.CUSTOM))

    /** The provider on screen. */
    val current: ProviderDraft get() = drafts.getValue(provider)

    fun draftOf(who: AiProvider): ProviderDraft = drafts.getValue(who)

    /** The first key typed for the provider on screen (what the old one-key form called "the key"). */
    var key: String
        get() = current.keys.firstOrNull()?.key.orEmpty()
        set(v) { if (current.keys.isEmpty()) current.keys.add(AiKey(v, "Key 1")) else current.keys[0] = current.keys[0].copy(key = v) }
    var model: String
        get() = current.model
        set(v) { current.model = v }
    var strong: String
        get() = current.strong
        set(v) { current.strong = v }

    var compareOn by mutableStateOf(CompareSettings.on(context))
    val compareModels = mutableStateListOf<CompareModel>().apply { addAll(CompareSettings.models(context)) }

    /** The first key typed for [who], whichever provider is on screen. */
    fun keyFor(who: AiProvider): String = draftOf(who).keys.firstOrNull { it.key.isNotBlank() }?.key.orEmpty()

    /** The quick model to use: what is typed, or the usual one when the box is empty. */
    fun quickModel(): String = model.trim().ifEmpty { FoodAiSettings.defaultModel(provider) }
    fun strongModel(): String = strong.trim().ifEmpty { FoodAiSettings.defaultStrong(provider) }

    /** Every model named on the form, to test: the quick ones then the think-harder ones, each once (at most [limit], so a long list does not eat the free allowance). */
    fun modelsToTest(limit: Int = 6): List<Pair<String, String>> {
        val quick = FoodAiSettings.modelList(quickModel()).map { "Quick" to it }
        val strongOnes = FoodAiSettings.modelList(strongModel()).map { "Think harder" to it }
        return (quick + strongOnes).distinctBy { it.second.lowercase() }.take(limit)
    }

    /** Puts a model picked from the list into [current]'s quick or think-harder field: it replaces the usual one, and is added after the ones already typed. */
    fun pick(which: Int, id: String) {
        val typed = if (which == 0) model else strong
        val usual = if (which == 0) FoodAiSettings.defaultModel(provider) else FoodAiSettings.defaultStrong(provider)
        val next = if (typed.isBlank() || typed.trim() == usual) id else FoodAiSettings.addModel(typed, id)
        if (which == 0) model = next else strong = next
    }

    /** Keeps every provider's keys and models, and makes the one on screen the one in use. */
    fun save(context: Context) {
        AiProvider.entries.forEach { who ->
            val d = draftOf(who)
            FoodAiSettings.savePool(context, who, d.keys.toList())
            FoodAiSettings.saveModels(context, who, d.model, d.strong)
        }
        FoodAiSettings.setCustomBase(context, customBase)
        FoodAiSettings.setProvider(context, provider)
        CompareSettings.save(context, compareOn, compareModels.toList())
    }
}

/** What to tell about a provider, and where to make a key. */
private fun providerHelp(provider: AiProvider): String = when (provider) {
    AiProvider.GEMINI -> "A free key from Google lets Kairos read food photos and words. Open Google AI Studio, sign in, choose Create API key, and paste it here."
    AiProvider.OPENROUTER -> "OpenRouter is one key for hundreds of models from many makers (Google, OpenAI, Anthropic, Meta and more). Make a key at openrouter.ai, " +
        "then pick any model that can read photos. Models whose name ends in :free cost nothing but are slower and limited."
    AiProvider.OPENAI -> "An OpenAI key (platform.openai.com). The default models read photos."
    AiProvider.ANTHROPIC -> "An Anthropic key (console.anthropic.com). Claude models read photos and words."
    AiProvider.GROQ -> "A Groq key (console.groq.com) is free to start and very fast. The default models read photos."
    AiProvider.DEEPSEEK -> "A DeepSeek key (platform.deepseek.com). DeepSeek reads words only, not photos, so it is used for typed meals and the assistant; a photo goes to another provider that has a key."
    AiProvider.NVIDIA -> "An NVIDIA key (build.nvidia.com) gives free credits for many open models. The default model reads photos."
    AiProvider.MISTRAL -> "A Mistral key (console.mistral.ai). The default models read photos."
    AiProvider.CUSTOM -> "Any provider that speaks the OpenAI chat format (Together, xAI, Cerebras, Fireworks, a server of your own): type its web address, a key and the model names."
}

/**
 * The form: who reads the photos, the keys (as many as you like, the next is used when one is used up), the two model names, and a test.
 * Shared by the AI page and the pop-up that asks for a key.
 */
@Composable
fun AiForm(draft: AiDraft) {
    val p = LocalPaper.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var checkText by remember { mutableStateOf("") }
    var checkOk by remember { mutableStateOf(true) }
    var picking by remember { mutableStateOf<Int?>(null) }
    val provider = draft.provider
    val current = draft.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AiProvider.entries.forEach { who ->
                PaperPill(who.label, who == provider, { draft.provider = who; checkText = "" })
            }
        }
        Text(providerHelp(provider), fontSize = 13.sp, color = p.ink2)
        if (provider.keyUrl.isNotEmpty()) {
            PaperButton("Open " + provider.keyUrl.substringBefore('/'), { uriHandler.openUri("https://" + provider.keyUrl) }, style = PaperButtonStyle.Ghost, small = true)
        }
        if (provider.custom) {
            PaperField(draft.customBase, { draft.customBase = it; checkText = "" }, "Web address", singleLine = true, placeholder = "https://api.together.xyz/v1")
        }
        current.keys.forEachIndexed { i, k ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                PaperField(k.key, { current.keys[i] = k.copy(key = it); checkText = "" }, if (current.keys.size > 1) "Key ${i + 1}" else "Key", singleLine = true)
                if (current.keys.size > 1 || k.label.isNotBlank() && k.use != KeyUse.BOTH) {
                    PaperField(k.label, { current.keys[i] = k.copy(label = it) }, "Name (to tell the keys apart)", singleLine = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaperButton(
                        "Used for: " + k.use.label,
                        { current.keys[i] = k.copy(use = KeyUse.entries[(k.use.ordinal + 1) % KeyUse.entries.size]) },
                        style = PaperButtonStyle.Ghost, small = true,
                    )
                    if (current.keys.size > 1) PaperButton("Remove", { current.keys.removeAt(i); checkText = "" }, style = PaperButtonStyle.Ghost, small = true)
                }
            }
        }
        PaperButton("Add another key", { current.keys.add(AiKey("", "Key " + (current.keys.size + 1))) }, style = PaperButtonStyle.Ghost, small = true)
        if (current.keys.size > 1) {
            Text(
                "Keys are tried in this order. When one is used up or refused, the next is used. Tap \"Used for\" to keep a key for food or for the assistant only." +
                    (if (provider == AiProvider.GEMINI) " Google counts the free allowance for each Google project, not each key: two keys made in the same project share one allowance. Make each key in a new project." else ""),
                fontSize = 12.sp, color = p.ink2,
            )
        }
        PaperField(draft.model, { draft.model = it; checkText = "" }, "Models (quick), in the order to try", placeholder = FoodAiSettings.defaultModel(provider).ifEmpty { "the model's name" })
        PaperButton("Choose a quick model from the list", { picking = 0 }, style = PaperButtonStyle.Ghost, small = true)
        PaperField(draft.strong, { draft.strong = it; checkText = "" }, "Models (think harder), in the order to try", placeholder = FoodAiSettings.defaultStrong(provider).ifEmpty { "the model's name" })
        PaperButton("Choose a think-harder model from the list", { picking = 1 }, style = PaperButtonStyle.Ghost, small = true)
        PaperButton(
            if (checking) "Testing…" else if (current.keys.count { it.key.isNotBlank() } > 1) "Test the keys" else "Test the key",
            {
                scope.launch {
                    checking = true
                    val typed = current.keys.filter { it.key.isNotBlank() }
                    val lines = ArrayList<String>()
                    var ok = true
                    typed.forEachIndexed { i, k ->
                        val result = FoodPhotoAi.checkKey(
                            provider, k.key,
                            draft.modelsToTest(),
                            if (provider.custom) draft.customBase else provider.base,
                        )
                        ok = ok && result.ok
                        lines += (if (typed.size > 1) (k.label.ifBlank { "Key ${i + 1}" } + ":\n") else "") + result.message
                    }
                    checkText = lines.joinToString("\n")
                    checkOk = ok
                    checking = false
                }
            },
            style = PaperButtonStyle.Ghost, small = true, enabled = !checking && draft.key.isNotBlank(),
        )
        if (checkText.isNotEmpty()) Text(checkText, fontSize = 12.5.sp, color = if (checkOk) p.ink2 else p.bad)
        Text(
            "Each box can hold several model names, separated by commas. They are tried in order, and when one is busy or its free allowance is used up the next one answers, so more names means fewer stops. " +
                "\"Quick\" is tried first for everyday logging; \"Think harder\" first for the button of that name and for long questions. \"Choose from the list\" asks the provider which models your key can use. " +
                "The test sends one short question to each model (at most six), not a photo.",
            fontSize = 12.sp, color = p.ink2,
        )
        Text("The keys stay on this phone and are not put in backups. If every key of this provider is used up, the other providers you added a key for are tried.", fontSize = 12.sp, color = p.ink2)
    }
    picking?.let { which ->
        if (provider == AiProvider.OPENROUTER) {
            OpenRouterModelsDialog(
                onPick = { id -> draft.pick(which, id); checkText = ""; picking = null },
                onDismiss = { picking = null },
            )
        } else {
            ModelListDialog(
                provider = provider,
                base = if (provider.custom) draft.customBase else provider.base,
                key = draft.keyFor(provider),
                onPick = { id -> draft.pick(which, id); checkText = "" },
                onDismiss = { picking = null },
            )
        }
    }
}

/** The models a provider offers this key, read from the provider, searchable. Tap one to add it; the pop-up stays open so several can be added. */
@Composable
fun ModelListDialog(provider: AiProvider, base: String, key: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val p = LocalPaper.current
    var models by remember { mutableStateOf<List<AiModels.Entry>?>(null) }
    var error by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var chatOnly by remember { mutableStateOf(true) }
    var attempt by remember { mutableStateOf(0) }
    var added by remember { mutableStateOf(listOf<String>()) }
    LaunchedEffect(attempt) {
        models = null
        error = ""
        try {
            models = AiModels.fetch(provider, base, key)
        } catch (e: PhotoAiException) {
            error = e.message.orEmpty()
        } catch (e: Exception) {
            error = "Could not load the list. Try again."
        }
    }
    PaperDialog(title = provider.company + " models", onDismiss = onDismiss, dismissText = "Done") {
        PaperField(query, { query = it }, "Search", singleLine = true, placeholder = "e.g. flash, llama, mini")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperPill("Chat models only", chatOnly, { chatOnly = !chatOnly })
        }
        val all = models
        when {
            error.isNotEmpty() -> {
                Text(error, fontSize = 13.sp, color = p.bad)
                PaperButton("Try again", { attempt++ }, style = PaperButtonStyle.Ghost, small = true)
            }
            all == null -> Text("Asking " + provider.company + " for the list…", fontSize = 13.sp, color = p.ink2)
            else -> {
                val shown = remember(all, query, chatOnly) { AiModels.filter(all, query, chatOnly) }
                Text(
                    shown.size.toString() + " models" + (if (shown.size > 100) ", the first 100 shown. Search to narrow it." else "") +
                        ". The list does not say which ones can read photos; if a photo fails, try another.",
                    fontSize = 12.sp, color = p.ink2,
                )
                LazyColumn(modifier = Modifier.fillMaxWidth().height(320.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(shown.take(100), key = { it.id }) { m ->
                        val on = m.id in added
                        Column(
                            modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { if (!on) { added = added + m.id; onPick(m.id) } }.padding(vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(m.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = p.ink, maxLines = 1)
                            Text(m.id + if (on) " · added" else "", fontSize = 12.sp, color = p.ink2)
                        }
                    }
                }
            }
        }
    }
}

/** The models OpenRouter offers, searchable. Tap one to use it. */
@Composable
fun OpenRouterModelsDialog(onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val p = LocalPaper.current
    var models by remember { mutableStateOf<List<OpenRouterAi.ModelInfo>?>(null) }
    var error by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var photosOnly by remember { mutableStateOf(true) }
    var freeOnly by remember { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(attempt) {
        models = null
        error = ""
        try {
            models = OpenRouterAi.fetchModels()
        } catch (e: PhotoAiException) {
            error = e.message.orEmpty()
        } catch (e: Exception) {
            error = "Could not load the list. Try again."
        }
    }
    PaperDialog(title = "OpenRouter models", onDismiss = onDismiss, dismissText = "Close") {
        PaperField(query, { query = it }, "Search", singleLine = true, placeholder = "e.g. gemini, claude, gpt, llama")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperPill("Reads photos", photosOnly, { photosOnly = !photosOnly })
            PaperPill("Free", freeOnly, { freeOnly = !freeOnly })
        }
        val all = models
        when {
            error.isNotEmpty() -> {
                Text(error, fontSize = 13.sp, color = p.bad)
                PaperButton("Try again", { attempt++ }, style = PaperButtonStyle.Ghost, small = true)
            }
            all == null -> Text("Loading the list…", fontSize = 13.sp, color = p.ink2)
            else -> {
                val shown = remember(all, query, photosOnly, freeOnly) { OpenRouterAi.filter(all, query, photosOnly, freeOnly) }
                Text(shown.size.toString() + " models" + (if (shown.size > 100) ", the first 100 shown. Search to narrow it." else ""), fontSize = 12.sp, color = p.ink2)
                LazyColumn(modifier = Modifier.fillMaxWidth().height(320.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    items(shown.take(100), key = { it.id }) { m ->
                        Column(
                            modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { onPick(m.id) }.padding(vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(m.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = p.ink, maxLines = 1)
                            Text(
                                m.id + (m.priceText().takeIf { it.isNotEmpty() }?.let { " · $it" } ?: "") + (if (m.readsPhotos) "" else " · text only"),
                                fontSize = 12.sp, color = p.ink2,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The pop-up that asks for a key the first time a photo or words are read. [onSaved] runs once a key is saved. */
@Composable
fun AiKeyDialog(onSaved: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val draft = remember { AiDraft(context) }
    PaperDialog(
        title = "Set up the AI reader",
        onDismiss = onDismiss,
        confirmText = "Save",
        onConfirm = {
            if (draft.key.isNotBlank()) {
                draft.save(context)
                onSaved()
            }
        },
    ) {
        Column(modifier = Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) { AiForm(draft) }
    }
}

/** Settings → AI: who reads food photos and words, with which key and models. */
@Composable
fun AiSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val p = LocalPaper.current
    BackHandler(onBack = onBack)
    val draft = remember { AiDraft(context) }
    var saved by remember { mutableStateOf(false) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { SettingsTop("AI", "Who reads your food photos and words", onBack) }
        item {
            PaperCard(modifier = Modifier.fillMaxWidth(), padding = 14.dp, shadow = false) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AiForm(draft)
                }
            }
        }
        item { CompareSettingsCard(draft) }
        item { ModelTestCard(draft) }
        item { TravelModeAiSettingsCard() }
        item {
            Text(
                "Only used when you press Camera, Gallery, Label or type a meal for the AI to read. What is sent is the photo or the words and your note, plus your own portion sizes and a few of your past corrections. " +
                    "Nothing else leaves the phone. Barcodes go to Open Food Facts, which sees only the number; so do the words you typed when you press Search packaged foods online.",
                fontSize = 12.sp, color = p.ink2,
            )
        }
        item {
            PaperButton(
                if (saved) "Saved" else "Save",
                { draft.save(context); saved = true },
                Modifier.fillMaxWidth(), enabled = !saved || draft.key.isNotBlank(),
            )
        }
    }
}

/** Lines that say a number looks wrong. Nothing is blocked; they only ask you to look again. */
@Composable
fun SanityNotes(notes: List<String>) {
    if (notes.isEmpty()) return
    val p = LocalPaper.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        notes.forEach { Text("Look again: $it", fontSize = 12.5.sp, color = p.bad) }
    }
}
