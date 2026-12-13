package com.lifetracker.app.data

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Matching by meaning, the embedding wire formats and the daily tidy of the assistant's memory. */
class AgentMemoryMeaningTest {
    private val now = 1_800_000_000_000L
    private val day = 86_400_000L
    private fun fact(id: String, text: String, pinned: Boolean = false, source: String = MemoryFact.AUTO, age: Long = 1) =
        MemoryFact(id, text, pinned, source, now - age * day, now - age * day, 0L, 0)

    private fun vec(vararg x: Float) = AgentEmbed.normalize(floatArrayOf(*x))

    @Test
    fun vectorsAreNormalizedComparedAndPacked() {
        val v = vec(3f, 4f)
        assertEquals(0.6f, v[0], 1e-6f)
        assertEquals(1.0, AgentEmbed.cosine(v, v), 1e-6)
        assertEquals(0.0, AgentEmbed.cosine(vec(1f, 0f), vec(0f, 1f)), 1e-9)
        assertEquals(0.0, AgentEmbed.cosine(vec(1f, 0f), vec(1f, 0f, 0f)), 1e-9)
        assertEquals(0, AgentEmbed.normalize(FloatArray(0)).size)
        assertArrayEquals(v, AgentEmbed.unpack(AgentEmbed.pack(v)), 0f)
        assertEquals(0, AgentEmbed.unpack("%%%").size)
    }

    @Test
    fun theTwoServicesSpeakTheirOwnFormats() {
        val g = JSONObject(AgentEmbed.geminiBody("gemini-embedding-001", listOf("a", "b"), query = true))
        val reqs = g.getJSONArray("requests")
        assertEquals(2, reqs.length())
        assertEquals("models/gemini-embedding-001", reqs.getJSONObject(0).getString("model"))
        assertEquals("RETRIEVAL_QUERY", reqs.getJSONObject(0).getString("taskType"))
        assertEquals(AgentEmbed.DIMS, reqs.getJSONObject(1).getInt("outputDimensionality"))
        assertEquals("RETRIEVAL_DOCUMENT", JSONObject(AgentEmbed.geminiBody("m", listOf("a"), query = false)).getJSONArray("requests").getJSONObject(0).getString("taskType"))
        val parsed = AgentEmbed.parseGemini("""{"embeddings":[{"values":[0.5,1.5]},{"values":[2]}]}""")
        assertEquals(2, parsed.size)
        assertEquals(1.5f, parsed[0][1], 0f)
        assertTrue(AgentEmbed.parseGemini("oops").isEmpty())

        val o = JSONObject(AgentEmbed.openAiBody("text-embedding-3-small", listOf("a")))
        assertEquals(AgentEmbed.DIMS, o.getInt("dimensions"))
        val out = AgentEmbed.parseOpenAi("""{"data":[{"index":1,"embedding":[2]},{"index":0,"embedding":[1]}]}""")
        assertEquals(listOf(1f, 2f), out.map { it[0] })
        assertTrue(AgentEmbed.parseOpenAi("{}").isEmpty())
    }

    @Test
    fun meaningFindsWhatWordsMiss() {
        val facts = listOf(fact("oats", "Usually eats oats in the morning"), fact("run", "Trains for a half marathon"), fact("tea", "Likes tea in the evening"))
        // no word of the message is in any fact, but the vectors say breakfast is near the oats
        val vectors = mapOf("oats" to vec(1f, 0.1f, 0f), "run" to vec(0f, 1f, 0f), "tea" to vec(0.3f, 0f, 1f))
        val query = vec(1f, 0f, 0f)
        assertTrue(AgentMemory.relevant(facts, "what do I have for breakfast", now).isEmpty())
        assertEquals(listOf("oats"), AgentMemory.relevant(facts, "what do I have for breakfast", now, query = query, vectors = vectors).map { it.id })
        // facts without a vector (made by another model) still match by words
        assertEquals(listOf("tea"), AgentMemory.relevant(facts, "tea", now, query = query, vectors = emptyMap()).map { it.id })
    }

    @Test
    fun nearlyIdenticalFactsAreShownOnce() {
        val facts = listOf(fact("a", "Likes strong black coffee in the morning"), fact("b", "Likes strong black coffee every morning"), fact("c", "Drinks coffee"))
        val got = AgentMemory.relevant(facts, "coffee", now).map { it.id }
        assertTrue(got.toString(), got.size == 2 && "c" in got)
    }

    @Test
    fun theTidyDropsRepeatsButNeverYoursOrPinned() {
        val facts = listOf(
            fact("old", "Usual breakfast is oats with banana", age = 30),
            fact("new", "Usual breakfast: oats with a banana", age = 2),
            fact("mine", "Usual breakfast is oats and banana", source = MemoryFact.USER, age = 90),
            fact("other", "Works at a bank"),
        )
        val (out, gone) = AgentMemory.dedupe(facts, emptyMap())
        assertEquals(2, gone)
        assertEquals(listOf("mine", "other"), out.map { it.id })
        // by meaning only
        val twins = listOf(fact("x", "Sleeps late on weekends"), fact("y", "Stays up late on Saturday and Sunday"))
        val vectors = mapOf("x" to vec(1f, 0.05f), "y" to vec(1f, 0.1f))
        assertEquals(listOf("x"), AgentMemory.dedupe(twins, vectors).first.map { it.id })
        assertEquals(2, AgentMemory.dedupe(twins, emptyMap()).first.size)
    }

    @Test
    fun theTidyPromptListsEveryFactAndMarksTheProtectedOnes() {
        val facts = listOf(fact("a1", "Weighs 80 kg"), fact("b2", "Never suggest alcohol", pinned = true))
        val p = AgentMemory.consolidatePrompt(facts)
        assertTrue(p, "[a1] " in p && "Weighs 80 kg" in p)
        assertTrue(p, "(protected) Never suggest alcohol" in p)
        assertTrue(!AgentMemory.worthConsolidating(facts))
        assertTrue(AgentMemory.worthConsolidating((1..15).map { fact("f$it", "Fact $it") }))
        assertEquals(10, AgentMemory.parseOps("""{"ops":[${(1..12).joinToString(",") { """{"op":"delete","id":"i$it"}""" }}]}""", max = 10).size)
    }
}
