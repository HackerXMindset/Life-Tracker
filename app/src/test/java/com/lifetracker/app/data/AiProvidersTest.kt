package com.lifetracker.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every provider can be asked, answers are read, and a used-up or refused key is told apart from a bad request. */
class AiProvidersTest {
    private val jpeg = byteArrayOf(1, 2, 3)

    @Test
    fun theProvidersAreDistinctAndHaveAddresses() {
        assertEquals(AiProvider.entries.size, AiProvider.entries.map { it.key }.toSet().size)
        for (p in AiProvider.entries) {
            if (p.custom) assertEquals("", p.base) else assertTrue("${p.key} ${p.base}", p.base.startsWith("https://") && !p.base.endsWith("/"))
            assertEquals(p, AiProvider.of(p.key))
        }
        // the ones asked for
        for (key in listOf("openrouter", "groq", "deepseek", "nvidia", "openai", "anthropic", "gemini", "custom")) assertEquals(key, AiProvider.of(key).key)
        assertFalse(AiProvider.DEEPSEEK.photos)
        assertEquals(AiStyle.ANTHROPIC, AiProvider.ANTHROPIC.style)
    }

    @Test
    fun anthropicGetsItsOwnHeadersAndPhotoBlock() {
        val r = AiWire.request(AiProvider.ANTHROPIC, AiProvider.ANTHROPIC.base, " sk-ant-1 ", "claude-sonnet-5-5", jpeg, "what is this")
        assertEquals("https://api.anthropic.com/v1/messages", r.url.toString())
        assertEquals("sk-ant-1", r.header("x-api-key"))
        assertEquals("2023-06-01", r.header("anthropic-version"))
        assertNull(r.header("Authorization"))
        val body = AiWire.anthropicBody(jpeg, "what is this", "claude-sonnet-5-5", 1000)
        val content = body.getJSONArray("messages").getJSONObject(0).getJSONArray("content")
        assertEquals("image", content.getJSONObject(0).getString("type"))
        assertEquals("image/jpeg", content.getJSONObject(0).getJSONObject("source").getString("media_type"))
        assertEquals("text", content.getJSONObject(1).getString("type"))
        assertEquals(1000, body.getInt("max_tokens"))
        // words only: no image block
        assertEquals(1, AiWire.anthropicBody(null, "hi", "m", 10).getJSONArray("messages").getJSONObject(0).getJSONArray("content").length())
    }

    @Test
    fun openAiStyleProvidersUseTheirOwnAddressAndABearerKey() {
        for (p in listOf(AiProvider.GROQ, AiProvider.DEEPSEEK, AiProvider.NVIDIA, AiProvider.OPENAI, AiProvider.MISTRAL)) {
            val r = AiWire.request(p, p.base, "k1", "some-model", null, "hi")
            assertEquals(p.base + "/chat/completions", r.url.toString())
            assertEquals("Bearer k1", r.header("Authorization"))
        }
        // an address typed in, with a slash at the end
        val custom = AiWire.request(AiProvider.CUSTOM, "https://api.together.xyz/v1/", "k", "m", null, "hi")
        assertEquals("https://api.together.xyz/v1/chat/completions", custom.url.toString())
        // OpenRouter keeps its own headers
        assertEquals("Kairos", AiWire.request(AiProvider.OPENROUTER, "", "k", "a/b", null, "hi").header("X-Title"))
    }

    @Test
    fun openAiItselfGetsTheNewerTokenFieldAndNoTemperature() {
        val openai = AiWire.openAiBody(AiProvider.OPENAI, jpeg, "hi", "gpt-4.1-mini", 500)
        assertEquals(500, openai.getInt("max_completion_tokens"))
        assertFalse(openai.has("max_tokens"))
        assertFalse(openai.has("temperature"))
        val groq = AiWire.openAiBody(AiProvider.GROQ, jpeg, "hi", "m", 500)
        assertEquals(500, groq.getInt("max_tokens"))
        assertTrue(groq.has("temperature"))
    }

    @Test
    fun answersAreReadFromBothFormats() {
        assertEquals("OK", AiWire.answerText(AiProvider.ANTHROPIC, """{"content":[{"type":"text","text":"O"},{"type":"text","text":"K"}],"stop_reason":"end_turn"}"""))
        assertEquals("hi", AiWire.answerText(AiProvider.GROQ, """{"choices":[{"message":{"content":"hi"},"finish_reason":"stop"}]}"""))
        assertEquals("hi", AiWire.answerText(AiProvider.OPENAI, """{"choices":[{"message":{"content":[{"type":"text","text":"hi"}]}}]}"""))
        for ((p, body) in listOf(
            AiProvider.ANTHROPIC to """{"content":[{"type":"text","text":"x"}],"stop_reason":"max_tokens"}""",
            AiProvider.GROQ to """{"choices":[{"message":{"content":"x"},"finish_reason":"length"}]}""",
            AiProvider.GROQ to """{"choices":[]}""",
            AiProvider.GROQ to "not json",
        )) {
            val failed = runCatching { AiWire.answerText(p, body) }.exceptionOrNull()
            assertTrue("$p $body", failed is PhotoAiException)
        }
    }

    @Test
    fun aRefusedKeyAndAUsedUpKeyAreToldApartFromABadRequest() {
        val bad = AiWire.failure(AiProvider.GROQ, 401, """{"error":{"message":"Invalid API Key"}}""", "m")
        assertTrue(bad.keyProblem)
        assertTrue("Groq" in bad.message!!)
        assertTrue(AiWire.failure(AiProvider.DEEPSEEK, 402, "", "m").keyProblem) // insufficient balance
        assertTrue(AiWire.failure(AiProvider.ANTHROPIC, 400, """{"error":{"type":"invalid_request_error","message":"Your credit balance is too low to access the Anthropic API."}}""", "m").keyProblem)
        assertTrue(AiWire.failure(AiProvider.OPENAI, 403, "", "m").keyProblem)
        val busy = AiWire.failure(AiProvider.ANTHROPIC, 529, """{"error":{"message":"Overloaded"}}""", "m")
        assertTrue(busy.busy)
        assertFalse(busy.keyProblem)
        assertTrue(AiWire.failure(AiProvider.OPENAI, 429, "", "m").busy)
        val plain = AiWire.failure(AiProvider.GROQ, 400, """{"error":{"message":"bad field"}}""", "m")
        assertFalse(plain.keyProblem || plain.busy)
        assertTrue("bad field" in plain.message!!)
        assertTrue(AiWire.failure(AiProvider.GROQ, 503, "", "m").server)
        assertTrue("llama" in AiWire.failure(AiProvider.GROQ, 404, "", "llama").message!!)
    }

    @Test
    fun aKeyThatWasUsedUpRestsUntilItIsBack() {
        val now = 1_000_000_000_000L
        AiHealth.clear()
        AiHealth.restModel(AiProvider.GEMINI, "keyA", "m1", now + 60_000)
        assertTrue(AiHealth.resting(AiProvider.GEMINI, "keyA", "m1", now))
        assertFalse(AiHealth.resting(AiProvider.GEMINI, "keyA", "m2", now)) // another model of the same key still works
        assertFalse(AiHealth.resting(AiProvider.GEMINI, "keyB", "m1", now)) // another key too
        assertFalse(AiHealth.resting(AiProvider.GEMINI, "keyA", "m1", now + 61_000))
        AiHealth.restKey(AiProvider.GROQ, "keyZ", now)
        assertTrue(AiHealth.resting(AiProvider.GROQ, "keyZ", "anything", now + 1_000))
        assertFalse(AiHealth.resting(AiProvider.GROQ, "keyZ", "anything", now + 7 * 60 * 60_000))
        AiHealth.clear()
        assertFalse(AiHealth.resting(AiProvider.GEMINI, "keyA", "m1", now))
    }

    @Test
    fun aDailyLimitRestsUntilCaliforniaMidnightAndAMinuteOneForAMinuteAndAHalf() {
        val now = 1_798_000_000_000L
        assertEquals(90_000L, AiHealth.coolFor("""{"error":{"message":"Rate limit reached: requests per minute"}}""", now))
        val daily = AiHealth.coolFor("""{"error":{"message":"Quota exceeded for metric GenerateRequestsPerDayPerProjectPerModel-FreeTier"}}""", now)
        assertTrue(daily in 1..(24 * 60 * 60_000L + 60_000L))
        assertEquals(now + daily, AiHealth.nextPacificMidnight(now))
        assertEquals("in a minute", AiHealth.inText(30_000))
        assertEquals("in 5 min", AiHealth.inText(5 * 60_000))
        assertEquals("in 3 h", AiHealth.inText(3 * 60 * 60_000))
    }

    @Test
    fun theKeyPoolKeepsOrderNamesAndWhatEachKeyIsFor() {
        val cleaned = FoodAiSettings.cleanPool(listOf(AiKey(" a ", ""), AiKey("", "empty"), AiKey("a", "dup"), AiKey("b", " second ", KeyUse.FOOD), AiKey("c", "", KeyUse.ASSISTANT)))
        assertEquals(listOf("a", "b", "c"), cleaned.map { it.key })
        assertEquals(listOf("Key 1", "second", "Key 3"), cleaned.map { it.label })
        val again = FoodAiSettings.decodePool(FoodAiSettings.encodePool(cleaned))!!
        assertEquals(cleaned, again)
        assertNull(FoodAiSettings.decodePool("not json"))
        assertTrue(KeyUse.BOTH.allows(KeyUse.FOOD) && KeyUse.FOOD.allows(KeyUse.FOOD))
        assertFalse(KeyUse.FOOD.allows(KeyUse.ASSISTANT))
        assertEquals(KeyUse.BOTH, KeyUse.of("junk"))
    }
}
