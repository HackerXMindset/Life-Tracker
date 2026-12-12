package com.lifetracker.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Several model names in one box, and the live model lists of each provider. */
class AiModelsTest {
    @Test
    fun aBoxCanHoldSeveralModelNames() {
        assertEquals(listOf("a", "b", "c"), FoodAiSettings.modelList(" a, b\nc ;; a "))
        assertEquals(emptyList<String>(), FoodAiSettings.modelList("  , \n"))
        assertEquals("a, b", FoodAiSettings.addModel("a", "b"))
        assertEquals("a, b", FoodAiSettings.addModel("a, b", "B"))
        assertEquals("a", FoodAiSettings.addModel("a", " "))
    }

    @Test
    fun geminiStartsWithSeveralModelsPerKind() {
        val quick = FoodAiSettings.modelList(AiProvider.GEMINI.quick)
        val strong = FoodAiSettings.modelList(AiProvider.GEMINI.strong)
        assertTrue(quick.size >= 2 && strong.size >= 2)
        assertEquals(FoodAiSettings.DEFAULT_MODEL, quick.first())
        assertEquals(FoodAiSettings.DEFAULT_STRONG_MODEL, strong.first())
        // the other providers keep one name
        assertEquals(1, FoodAiSettings.modelList(AiProvider.OPENAI.quick).size)
    }

    @Test
    fun geminiListKeepsOnlyModelsThatCanChat() {
        val body = """{"models":[
            {"name":"models/gemini-3.5-flash-lite","displayName":"Gemini 3.5 Flash Lite","supportedGenerationMethods":["generateContent","countTokens"]},
            {"name":"models/text-embedding-9","displayName":"Embedding","supportedGenerationMethods":["embedContent"]}],
            "nextPageToken":"abc"}"""
        val (list, next) = AiModels.parse(AiProvider.GEMINI, body)
        assertEquals(listOf("gemini-3.5-flash-lite"), list.map { it.id })
        assertEquals("Gemini 3.5 Flash Lite", list[0].name)
        assertEquals("abc", next)
    }

    @Test
    fun openAiStyleAndAnthropicListsAreRead() {
        val openai = """{"data":[{"id":"gpt-4.1-mini"},{"id":"text-embedding-3-small"},{"id":"whisper-1"}]}"""
        val (list, next) = AiModels.parse(AiProvider.OPENAI, openai)
        assertEquals(3, list.size)
        assertNull(next)
        assertEquals(listOf("gpt-4.1-mini"), AiModels.filter(list, "", chatOnly = true).map { it.id })
        assertEquals(3, AiModels.filter(list, "", chatOnly = false).size)
        val claude = """{"data":[{"id":"claude-haiku-4-5-20251001","display_name":"Claude Haiku 4.5"}],"has_more":false}"""
        val (c, _) = AiModels.parse(AiProvider.ANTHROPIC, claude)
        assertEquals("Claude Haiku 4.5", c[0].name)
        assertEquals(1, AiModels.filter(c, "haiku 4", chatOnly = true).size)
        assertTrue(AiModels.filter(c, "gpt", chatOnly = true).isEmpty())
    }

    @Test
    fun garbageGivesAnEmptyList() {
        assertTrue(AiModels.parse(AiProvider.GROQ, "<html>").first.isEmpty())
        assertTrue(AiModels.parse(AiProvider.GEMINI, "{}").first.isEmpty())
        assertFalse(AiModels.isChatLike("text-embedding-004"))
    }
}
