package com.lifetracker.app.data

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentSearchTest {
    private val today = LocalDate.parse("2026-12-09")

    private fun doc(title: String, text: String = "", date: String = "2026-12-01", type: String = "money") =
        SearchDoc(type, "#abc", date, title, text, "$date $title $text".trim())

    private fun find(q: String, vararg docs: SearchDoc) = AgentSearch.search(docs.toList(), AgentSearch.parse(q), today).map { it.doc.title }

    @Test
    fun wordsAreLowercasedAndSplit() {
        assertEquals(listOf("rahul", "s", "chai", "50"), AgentSearch.words("Rahul's Chai, 50!"))
        assertTrue(AgentSearch.words("  ").isEmpty())
    }

    @Test
    fun theQuerySyntaxIsParsed() {
        val q = AgentSearch.parse("rahul OR priya biryani -tea \"night out\"")
        assertEquals(listOf(listOf("rahul", "priya"), listOf("biryani")), q.groups)
        assertEquals(listOf("tea"), q.not)
        assertEquals(listOf("night out"), q.phrases)
        assertTrue(AgentSearch.parse("   ").isEmpty)
        assertTrue(AgentSearch.parse("-tea").isEmpty)
    }

    @Test
    fun aCloseSpellingStillFinds() {
        assertEquals(listOf("Biryani"), find("biriyani", doc("Biryani"), doc("Pizza")))
        assertEquals(listOf("Donation"), find("donaton", doc("Donation")))
    }

    @Test
    fun shortWordsAreNotMatchedLoosely() {
        assertTrue(find("tea", doc("Ten")).isEmpty())
        assertTrue(find("gym", doc("Gem")).isEmpty())
    }

    @Test
    fun theStartOfAWordMatches() {
        assertEquals(listOf("Donations to temple"), find("donat", doc("Donations to temple")))
        assertTrue(find("do", doc("Donation")).isEmpty())
    }

    @Test
    fun everyWordMustMatch() {
        assertEquals(listOf("Rahul biryani"), find("rahul biryani", doc("Rahul biryani"), doc("Rahul chai"), doc("Priya biryani")))
    }

    @Test
    fun orAcceptsEitherAlternative() {
        assertEquals(setOf("Rahul chai", "Priya chai"), find("rahul OR priya chai", doc("Rahul chai"), doc("Priya chai"), doc("Amit chai")).toSet())
    }

    @Test
    fun aLeftOutWordExcludes() {
        assertEquals(listOf("Chai"), find("chai -sugar", doc("Chai"), doc("Chai", "with sugar")))
    }

    @Test
    fun aPhraseMustAppearAsWritten() {
        assertEquals(listOf("Night out with friends"), find("\"night out\"", doc("Night out with friends"), doc("Out for the night")))
    }

    @Test
    fun aNameCountsMoreThanANote() {
        val names = find("gym", doc("Notes", "went to the gym today"), doc("Gym membership"))
        assertEquals(listOf("Gym membership", "Notes"), names)
    }

    @Test
    fun newerThingsRankAboveOlderOnes() {
        val names = find("chai", doc("Chai old", date = "2025-01-01"), doc("Chai new", date = "2026-12-08"))
        assertEquals(listOf("Chai new", "Chai old"), names)
    }

    @Test
    fun anExactWordBeatsAStartOfWord() {
        assertEquals(listOf("Rent", "Rental car"), find("rent", doc("Rental car"), doc("Rent")))
    }

    @Test
    fun anAmountCanBeFound() {
        assertEquals(listOf("Donation"), find("50", doc("Donation", "expense 50"), doc("Tea", "expense 20")))
    }

    @Test
    fun editDistanceStopsEarly() {
        assertEquals(1, AgentSearch.distance("kitten", "sitten", 1))
        assertEquals(0, AgentSearch.distance("same", "same", 1))
        assertEquals(2, AgentSearch.distance("abcdef", "abcxyz", 1))
        assertEquals(2, AgentSearch.distance("a", "abc", 1))
    }

    @Test
    fun theReportListsHitsBestFirstWithTheirType() {
        val hits = AgentSearch.search(listOf(doc("Rent", type = "money"), doc("Rent talk", "we spoke", type = "chat")), AgentSearch.parse("rent"), today)
        val text = AgentSearch.report("rent", hits)
        assertTrue(text, text.startsWith("FIND \"rent\": 2 matches, best first:"))
        assertTrue(text, text.contains("- [money] "))
        assertTrue(text, text.contains("- [chat] "))
    }

    @Test
    fun noMatchesSaysHowToTryAgain() {
        val text = AgentSearch.report("zzz", emptyList())
        assertTrue(text, text.contains("no matches"))
        assertTrue(text, text.contains("OR"))
    }

    @Test
    fun aSnippetCentresOnTheMatch() {
        val long = "x".repeat(300) + " the protein plan we agreed " + "y".repeat(300)
        val s = AgentSearch.snippet(long, AgentSearch.parse("protein"))
        assertTrue(s, s.contains("protein"))
        assertTrue(s, s.startsWith("…") && s.endsWith("…"))
        assertEquals("short text", AgentSearch.snippet("short text", AgentSearch.parse("short")))
    }

    @Test
    fun theFindLookupIsAcceptedWithOrWithoutDates() {
        val ok = AgentLookups.clean(AgentLookup("find", "", "", "rahul biryani"), today)!!
        assertEquals("find", ok.what)
        assertEquals("2000-01-01", ok.from)
        assertEquals("2026-12-09", ok.to)
        assertEquals("rahul biryani", ok.query)
        assertNotNull(AgentLookups.clean(AgentLookup("find", "2026-11-01", "2026-12-01", "gym"), today))
        assertNull(AgentLookups.clean(AgentLookup("find", "", "", "  "), today))
        assertNull(AgentLookups.clean(AgentLookup("find", "", "", "-tea"), today))
        assertNull(AgentLookups.clean(AgentLookup("find", "nope", "", "gym"), today))
    }

    @Test
    fun findIsNotTiedToOneAreaAndThePromptTeachesIt() {
        assertNull(AgentVisibility.areaOfLookup("find"))
        val p = AgentRules.prompt("snap", emptyList(), "hi", "2026-12-09", "Wed 10:00", false)
        assertTrue(p.contains("\"what\":\"find\""))
        assertTrue(p.contains("before you ever say that something does not exist"))
    }

    @Test
    fun theModelsFindLookupIsParsed() {
        val turn = AgentRules.parse("""{"reply":"","actions":[],"lookup":[{"what":"find","query":"rahul OR priya"}]}""", { "id" })
        assertEquals(1, turn.lookups.size)
        assertEquals("rahul OR priya", turn.lookups[0].query)
    }
}
