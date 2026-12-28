package com.lifetracker.app.food

import com.lifetracker.app.data.AiProvider
import com.lifetracker.app.data.FoodAiText
import com.sun.jna.platform.win32.Crypt32Util
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** Your AI provider, keys and model names. */
data class AiSetup(
    val provider: AiProvider = AiProvider.GEMINI,
    val keys: Map<AiProvider, List<String>> = emptyMap(),
    val quick: Map<AiProvider, String> = emptyMap(),
    val strong: Map<AiProvider, String> = emptyMap(),
    /** The web address for "Other (OpenAI style)". */
    val customBase: String = "",
) {
    fun keysOf(p: AiProvider): List<String> = keys[p].orEmpty()

    /** The models to ask, in order: what you typed, or the phone's usual ones. */
    fun models(p: AiProvider, strongFirst: Boolean): List<String> {
        val small = FoodAiText.modelList(quick[p].orEmpty().ifBlank { p.quick })
        val big = FoodAiText.modelList(strong[p].orEmpty().ifBlank { p.strong })
        return (if (strongFirst) big + small else small + big).distinctBy { it.lowercase() }
    }

    fun base(p: AiProvider): String = if (p.custom) customBase else p.base

    /** Adds a key to [p]'s list. A key has no spaces or line breaks, so anything else is refused (null). */
    fun withKey(p: AiProvider, key: String): AiSetup? {
        val clean = key.trim()
        if (clean.isEmpty() || clean.any { it.code !in 33..126 }) return null
        return copy(keys = keys + (p to (keysOf(p) + clean).distinct()))
    }

    fun withoutKey(p: AiProvider, key: String): AiSetup = copy(keys = keys + (p to (keysOf(p) - key)))
}

/**
 * Keeps [AiSetup] in a file that Windows encrypts for your account (DPAPI), so another account, or a copy of the file on another
 * PC, cannot read your keys. It is not part of any backup or sync.
 */
class AiKeyStore(
    private val file: File,
    private val protect: (ByteArray) -> ByteArray = { Crypt32Util.cryptProtectData(it) },
    private val unprotect: (ByteArray) -> ByteArray = { Crypt32Util.cryptUnprotectData(it) },
) {
    /** What is saved; an empty setup when there is nothing, or it cannot be read (copied from another PC, say). */
    fun load(): AiSetup = runCatching {
        if (!file.exists()) return AiSetup()
        val json = JSONObject(String(unprotect(file.readBytes()), Charsets.UTF_8))
        val keys = json.optJSONObject("keys") ?: JSONObject()
        val quick = json.optJSONObject("quick") ?: JSONObject()
        val strong = json.optJSONObject("strong") ?: JSONObject()
        AiSetup(
            provider = AiProvider.of(json.optString("provider")),
            keys = AiProvider.entries.associateWith { p ->
                keys.optJSONArray(p.key)?.let { list -> (0 until list.length()).map { list.getString(it) } }.orEmpty()
            },
            quick = AiProvider.entries.associateWith { quick.optString(it.key) },
            strong = AiProvider.entries.associateWith { strong.optString(it.key) },
            customBase = json.optString("customBase"),
        )
    }.getOrElse { AiSetup() }

    fun save(setup: AiSetup) {
        val json = JSONObject()
            .put("provider", setup.provider.key)
            .put("keys", JSONObject().also { o -> setup.keys.forEach { (p, list) -> o.put(p.key, JSONArray(list)) } })
            .put("quick", JSONObject().also { o -> setup.quick.forEach { (p, name) -> o.put(p.key, name) } })
            .put("strong", JSONObject().also { o -> setup.strong.forEach { (p, name) -> o.put(p.key, name) } })
            .put("customBase", setup.customBase)
        file.absoluteFile.parentFile?.mkdirs()
        val part = File(file.absolutePath + ".part")
        part.writeBytes(protect(json.toString().toByteArray(Charsets.UTF_8)))
        if (!part.renameTo(file)) {
            file.delete()
            check(part.renameTo(file)) { "the key file could not be replaced" }
        }
    }
}
