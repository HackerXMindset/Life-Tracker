package com.lifetracker.app.data

import java.util.Base64
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * The requests, answers and error messages of every provider that is not Gemini: Anthropic's own format, the OpenAI format used by
 * OpenAI, Groq, DeepSeek, NVIDIA, Mistral and any address typed in, and OpenRouter (which keeps its own file for its model list).
 */
object AiWire {
    private val JSON = "application/json; charset=utf-8".toMediaType()
    const val ANTHROPIC_VERSION = "2023-06-01"
    private const val MAX_TOKENS = 4000

    /** The base address with no closing slash. */
    fun cleanBase(base: String): String = base.trim().trimEnd('/')

    /** One request to [provider] at [base] with [key]. [jpeg] is null for words only. */
    fun request(provider: AiProvider, base: String, key: String, model: String, jpeg: ByteArray?, prompt: String, maxTokens: Int = MAX_TOKENS): Request {
        val root = cleanBase(base.ifBlank { provider.base })
        return when {
            provider.style == AiStyle.ANTHROPIC -> Request.Builder()
                .url("$root/messages")
                .addHeader("x-api-key", key.trim())
                .addHeader("anthropic-version", ANTHROPIC_VERSION)
                .post(anthropicBody(jpeg, prompt, model, maxTokens).toString().toRequestBody(JSON))
                .build()
            provider == AiProvider.OPENROUTER -> OpenRouterAi.request("/chat/completions", key)
                .post(OpenRouterAi.requestBody(jpeg, prompt, model, maxTokens).toString().toRequestBody(JSON))
                .build()
            else -> Request.Builder()
                .url("$root/chat/completions")
                .addHeader("Authorization", "Bearer " + key.trim())
                .post(openAiBody(provider, jpeg, prompt, model, maxTokens).toString().toRequestBody(JSON))
                .build()
        }
    }

    /** Anthropic's Messages format: the photo is a base64 block in front of the words. */
    fun anthropicBody(jpeg: ByteArray?, prompt: String, model: String, maxTokens: Int): JSONObject {
        val content = JSONArray()
        if (jpeg != null) {
            content.put(
                JSONObject().put("type", "image").put(
                    "source",
                    JSONObject().put("type", "base64").put("media_type", "image/jpeg").put("data", Base64.getEncoder().encodeToString(jpeg)),
                ),
            )
        }
        content.put(JSONObject().put("type", "text").put("text", prompt))
        return JSONObject()
            .put("model", model.trim())
            .put("max_tokens", maxTokens)
            .put("temperature", 0.2)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", content)))
    }

    /**
     * The OpenAI chat format. OpenAI's own newer models refuse "max_tokens" and a temperature other than the default, so for OpenAI the
     * limit is sent as "max_completion_tokens" and no temperature is sent; everyone else keeps the usual fields.
     */
    fun openAiBody(provider: AiProvider, jpeg: ByteArray?, prompt: String, model: String, maxTokens: Int): JSONObject {
        val body = OpenRouterAi.requestBody(jpeg, prompt, model, maxTokens)
        if (provider == AiProvider.OPENAI) {
            body.remove("max_tokens")
            body.remove("temperature")
            body.put("max_completion_tokens", maxTokens)
        }
        return body
    }

    /** The text of the answer, or an error that says what to do. */
    fun answerText(provider: AiProvider, body: String): String {
        if (provider == AiProvider.OPENROUTER) return OpenRouterAi.answerText(body)
        val root = runCatching { JSONObject(body) }.getOrNull() ?: throw PhotoAiException("The answer was not readable. Try again.")
        if (provider.style == AiStyle.ANTHROPIC) {
            val blocks = root.optJSONArray("content") ?: throw PhotoAiException("${provider.company} gave no answer. Try again.")
            if (root.optString("stop_reason") == "max_tokens") throw PhotoAiException("The answer was cut short. Try again, or use the stronger model.")
            val text = (0 until blocks.length()).joinToString("") { i -> blocks.optJSONObject(i)?.takeIf { it.optString("type") == "text" }?.optString("text").orEmpty() }
            if (text.isBlank()) throw PhotoAiException("The model gave an empty answer. Try again.")
            return text
        }
        root.optJSONObject("error")?.let { throw failure(provider, 500, body, "") }
        val choice = root.optJSONArray("choices")?.optJSONObject(0) ?: throw PhotoAiException("${provider.company} gave no answer. Try again.")
        if (choice.optString("finish_reason") == "length") throw PhotoAiException("The answer was cut short. Try again, or use the stronger model.")
        val raw = choice.optJSONObject("message")?.opt("content")
        val text = when (raw) {
            is String -> raw
            is JSONArray -> (0 until raw.length()).joinToString("") { i ->
                val part = raw.opt(i)
                if (part is JSONObject) part.optString("text") else part?.toString().orEmpty()
            }
            else -> ""
        }
        if (text.isBlank()) throw PhotoAiException("The model gave an empty answer. Try again.")
        return text
    }

    /** The provider's own words about what went wrong ("error": {"message": ...} in both formats). */
    fun detail(body: String): String {
        val err = runCatching { JSONObject(body).opt("error") }.getOrNull()
        return when (err) {
            is JSONObject -> err.optString("message")
            is String -> err
            else -> ""
        }.trim()
    }

    /**
     * What went wrong, said so that you know what to do. A key that is refused, or one with no credit, is marked [PhotoAiException.keyProblem]
     * so the next key is tried; a busy one is marked [PhotoAiException.busy] (with how long to wait) so the next model is tried.
     */
    fun failure(provider: AiProvider, code: Int, body: String, model: String, nowMs: Long = System.currentTimeMillis()): PhotoAiException {
        val why = detail(body)
        val who = provider.label
        val named = if (model.isNotBlank()) " (model $model)" else ""
        val low = why.lowercase()
        return when {
            code == 401 -> PhotoAiException("$who did not accept the key. Check it in the AI settings.", keyProblem = true)
            code == 402 || ("credit balance" in low) || ("insufficient" in low && ("balance" in low || "quota" in low || "credit" in low)) ->
                PhotoAiException("$who says there is no credit left on this key. Add credit, or add another key.", keyProblem = true)
            code == 403 -> PhotoAiException("$who refused this key" + (if (why.isNotEmpty()) ": $why" else "") + ". Check the key and the model$named.", keyProblem = true)
            code == 404 -> PhotoAiException(
                if ("image" in low) "The model $model cannot read photos. Choose one that takes images in the AI settings."
                else "$who has no model called $model. Check the name in the AI settings.",
            )
            code == 408 || code == 429 || code == 529 ->
                PhotoAiException("This model is busy, or its allowance is used up for now ($who). Try the other model, or wait a minute.", busy = true, coolMs = AiHealth.coolFor(body, nowMs))
            code == 400 || code == 413 || code == 422 ->
                PhotoAiException("$who refused the request$named" + (if (why.isNotEmpty()) ": $why" else "") + ". Check the model name in the AI settings.")
            else -> PhotoAiException("$who had a problem (error $code). Try again in a minute.", server = code >= 500)
        }
    }

    /** One tiny question per model with the key as typed, so a wrong key or model name shows up now. */
    fun checkRequest(provider: AiProvider, base: String, key: String, model: String): Request = request(provider, base, key, model, null, "Reply with the word OK.", 64)
}
