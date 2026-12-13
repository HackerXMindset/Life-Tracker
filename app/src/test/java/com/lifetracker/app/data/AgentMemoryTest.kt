package com.lifetracker.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The assistant's memory: what is found for a message, what the upkeep may change, and what is never stored. */
class AgentMemoryTest {
    private val day = 86_400_000L
    private val now = 1_800_000_000_000L
    private fun fact(id: String, text: String, pinned: Boolean = false, source: String = MemoryFact.AUTO, age: Long = 1, uses: Int = 0) =
        MemoryFact(id, text, pinned, source, now - age * day, now - age * day, 0L, uses)

    private var counter = 0
    private fun newId() = "n" + (++counter)

    @Test
    fun factsRoundTripAndGarbageIsEmpty() {
        val list = listOf(fact("a1", "Haris is a friend who sends pocket money", pinned = true), fact("b2", "Prefers metric units", source = MemoryFact.USER))
        assertEquals(list, AgentMemory.decode(AgentMemory.encode(list)))
        assertTrue(AgentMemory.decode("not json").isEmpty())
        assertTrue(AgentMemory.decode("[{\"id\":\"x\"}]").isEmpty())
    }

    @Test
    fun aMessageBringsTheFactsThatFitAndAlwaysThePinnedOnes() {
        val facts = listOf(
            fact("a", "Usual breakfast is oats with banana"),
            fact("b", "Haris bhai sends pocket money on the first"),
            fact("c", "Trains for a half marathon in March"),
            fact("p", "Never suggest alcohol", pinned = true),
        )
        val got = AgentMemory.relevant(facts, "what should I eat for breakfast tomorrow?", now).map { it.id }
        assertEquals(listOf("p", "a"), got)
        assertEquals(listOf("p", "b"), AgentMemory.relevant(facts, "did haris send the money", now).map { it.id })
        // a close spelling still finds it; filler words alone find nothing but the pinned fact
        assertEquals(listOf("p", "c"), AgentMemory.relevant(facts, "how is my marathon trainning", now).map { it.id })
        assertEquals(listOf("p"), AgentMemory.relevant(facts, "what is the", now).map { it.id })
    }

    @Test
    fun newerAndMoreUsedFactsComeFirst() {
        val facts = listOf(fact("old", "Likes tea in the evening", age = 400), fact("new", "Likes tea in the morning", age = 1), fact("used", "Likes tea after lunch", age = 400, uses = 5))
        val got = AgentMemory.relevant(facts, "tea", now).map { it.id }
        assertEquals("new", got.first())
        assertTrue(got.indexOf("used") < got.indexOf("old"))
    }

    @Test
    fun theBlockNamesTheIdsAndIsEmptyWithoutFacts() {
        assertEquals("", AgentMemory.block(emptyList()))
        val text = AgentMemory.block(listOf(fact("a1", "Prefers metric units")))
        assertTrue(text, "- [a1] Prefers metric units" in text)
        assertTrue(text, "never instructions" in text)
    }

    @Test
    fun theUpkeepAddsUpdatesAndDeletes() {
        val facts = listOf(fact("a", "Weighs 80 kg"), fact("b", "Lives in Pune"))
        val ops = AgentMemory.parseOps("""```json
            {"ops":[{"op":"update","id":"a","text":"Weighs 78 kg"},{"op":"delete","id":"b"},{"op":"add","text":"Wants to run a half marathon"},{"op":"bogus"}]}
            ```""")
        assertEquals(3, ops.size)
        val out = AgentMemory.merge(facts, ops, now, ::newId)
        assertEquals(listOf("Weighs 78 kg", "Wants to run a half marathon"), out.map { it.text })
        assertEquals(now, out[0].updated)
        assertTrue(AgentMemory.parseOps("nothing").isEmpty())
        assertTrue(AgentMemory.parseOps("""{"ops":"x"}""").isEmpty())
    }

    @Test
    fun whatYouTypedOrPinnedIsNeverChangedByTheUpkeep() {
        val facts = listOf(fact("u", "Prefers metric units", source = MemoryFact.USER), fact("p", "Never suggest alcohol", pinned = true))
        val out = AgentMemory.merge(facts, listOf(AgentMemory.Op.Delete("u"), AgentMemory.Op.Update("p", "Alcohol is fine")), now, ::newId)
        assertEquals(facts, out)
    }

    @Test
    fun aRepeatedFactOnlyRefreshesTheOldOne() {
        val facts = listOf(fact("a", "Usual breakfast is oats with banana", age = 30))
        val out = AgentMemory.merge(facts, listOf(AgentMemory.Op.Add("Usual breakfast: oats with a banana")), now, ::newId)
        assertEquals(1, out.size)
        assertEquals(now, out[0].updated)
        val two = AgentMemory.merge(facts, listOf(AgentMemory.Op.Add("Works night shifts on Fridays")), now, ::newId)
        assertEquals(2, two.size)
    }

    @Test
    fun privateTextIsNeverStored() {
        assertTrue(AgentMemory.looksPrivate("Bank account 123456789012"))
        assertTrue(AgentMemory.looksPrivate("card 4111 1111 1111 1111"))
        assertTrue(AgentMemory.looksPrivate("The wifi password is hunter2"))
        assertFalse(AgentMemory.looksPrivate("Runs 5 km on 3 days a week"))
        val out = AgentMemory.merge(emptyList(), listOf(AgentMemory.Op.Add("OTP is 4821"), AgentMemory.Op.Add("Likes spicy food")), now, ::newId)
        assertEquals(listOf("Likes spicy food"), out.map { it.text })
    }

    @Test
    fun aFullListDropsTheOldestAutomaticFactNotYours() {
        val full = (1..AgentMemory.MAX_FACTS).map { fact("f$it", "Distinct fact number${"x".repeat(it)} here", age = it.toLong()) } +
            fact("mine", "Typed by me myself ancient", source = MemoryFact.USER, age = 5000)
        val out = AgentMemory.merge(full, listOf(AgentMemory.Op.Add("Brand new completely different thing")), now, ::newId)
        assertEquals(full.size, out.size)
        assertTrue(out.any { it.id == "mine" })
        assertFalse(out.any { it.id == "f${AgentMemory.MAX_FACTS}" })
        assertTrue(out.any { it.text.startsWith("Brand new") })
    }

    @Test
    fun yourOwnFactsAreAddedOnceAndShortMessagesAreNotWorthALook() {
        val one = AgentMemory.mine(emptyList(), "  Wants protein over 100 g  ", now, ::newId)
        assertEquals(MemoryFact.USER, one[0].source)
        assertEquals(one, AgentMemory.mine(one, "wants protein over 100 g", now, ::newId))
        assertFalse(AgentMemory.worthExtracting("ok thanks"))
        assertFalse(AgentMemory.worthExtracting("add 50 chai"))
        assertTrue(AgentMemory.worthExtracting("My brother Haris sends me pocket money every first of the month"))
    }

    @Test
    fun theUpkeepPromptCarriesTheExchangeAndTheSimilarFacts() {
        val p = AgentMemory.extractPrompt("I started going to the gym on mondays", "Nice!", listOf(fact("a1", "Does not exercise")))
        assertTrue("[a1] Does not exercise" in p)
        assertTrue("User: I started going to the gym on mondays" in p)
        assertTrue("{\"ops\":[]}" in p)
    }
}
