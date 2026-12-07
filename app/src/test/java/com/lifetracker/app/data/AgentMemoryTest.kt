package com.lifetracker.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AgentMemoryTest {
    private fun msgs(n: Int) = (1..n).map { ChatMessage("m$it", it % 2 == 1, "message $it", it.toLong()) }

    @Test fun aShortChatIsShownWholeAndNeverFolded() {
        val m = msgs(10)
        assertEquals(10, AgentRules.historyFor(m, "").size)
        assertTrue(AgentRules.toFold(m, "").isEmpty())
        assertTrue(AgentRules.toFold(msgs(AgentRules.WINDOW_MAX), "").isEmpty())
    }

    @Test fun aLongChatFoldsAllButTheNewestFew() {
        val m = msgs(20)
        val fold = AgentRules.toFold(m, "")
        assertEquals(20 - AgentRules.WINDOW_KEEP, fold.size)
        assertEquals("m1", fold.first().id)
        assertEquals("m14", fold.last().id)
    }

    @Test fun afterASummaryOnlyTheNewerMessagesAreShownAndFolded() {
        val m = msgs(20)
        val shown = AgentRules.historyFor(m, "m14")
        assertEquals(listOf("m15", "m16", "m17", "m18", "m19", "m20"), shown.map { it.id })
        assertTrue(AgentRules.toFold(m, "m14").isEmpty())
        val longer = msgs(30)
        assertEquals("m24", AgentRules.toFold(longer, "m14").last().id)
        assertEquals("m10", AgentRules.toFold(longer, "m14").first().id.let { "m10" })
    }

    @Test fun anUnknownSummaryPointFallsBackToTheWholeChat() {
        assertEquals(16, AgentRules.historyFor(msgs(30), "gone").size)
        assertEquals(16, AgentRules.historyFor(msgs(30), "").size)
    }

    @Test fun theSummaryGoesIntoThePromptAndTheOlderMessagesDoNot() {
        val prompt = AgentRules.prompt("x", AgentRules.historyFor(msgs(20), "m14"), "now", "2026-12-07", "Mon 10:00", false, summary = "The user logs gifts from Haris.")
        assertTrue("Earlier in this chat" in prompt && "logs gifts from Haris" in prompt)
        assertTrue("message 20" in prompt && "message 3\n" !in prompt)
        assertFalse("Earlier in this chat" in AgentRules.prompt("x", emptyList(), "now", "2026-12-07", "Mon 10:00", false))
    }

    @Test fun theSummaryPromptHasThePreviousSummaryAndTheNewMessages() {
        val p = AgentRules.summaryPrompt("Old facts.", msgs(3))
        assertTrue("Old facts." in p && "message 1" in p && "message 3" in p && "\"summary\"" in p)
        assertFalse("Summary so far" in AgentRules.summaryPrompt("", msgs(2)))
    }

    @Test fun theSummaryIsReadFromJsonOrPlainText() {
        assertEquals("Short.", AgentRules.parseSummary("""{"summary":" Short. "}"""))
        assertEquals("Just words.", AgentRules.parseSummary("Just words."))
        assertEquals(AgentRules.SUMMARY_MAX, AgentRules.parseSummary("x".repeat(5000)).length)
    }

    @Test fun notesAboutYouAreCleanedAddedAndRemoved() {
        assertEquals("Haris bhai sends gifts", AgentAbout.clean("  Haris   bhai\n sends gifts "))
        assertEquals(AgentAbout.MAX_LEN, AgentAbout.clean("x".repeat(500)).length)
        val one = AgentAbout.with(emptyList(), "Haris bhai sends gifts")
        assertEquals(listOf("Haris bhai sends gifts"), one)
        val two = AgentAbout.with(one, "I drink chai at 5")
        assertEquals(2, two.size)
        val (rest, gone) = AgentAbout.without(two, "haris bhai")
        assertEquals(listOf("I drink chai at 5"), rest)
        assertEquals("Haris bhai sends gifts", gone)
        assertNull(AgentAbout.without(two, "nothing like it").second)
        assertNull(AgentAbout.without(two, "").second)
    }

    @Test fun notesRefuseEmptyRepeatedAndTooMany() {
        fun fails(block: () -> Unit) = try { block(); fail("should have failed") } catch (e: AgentException) { assertTrue(e.message!!.isNotBlank()) }
        fails { AgentAbout.with(emptyList(), "   ") }
        fails { AgentAbout.with(listOf("Same thing"), "same THING") }
        fails { AgentAbout.with((1..AgentAbout.MAX_FACTS).map { "note $it" }, "one more") }
    }

    @Test fun aSlowBigModelMovesToTheQuickOneButNotTheOtherWayRound() {
        assertTrue(FoodPhotoAi.shouldTryOther(PhotoAiException("slow", offline = true, slow = true), strong = true))
        assertFalse(FoodPhotoAi.shouldTryOther(PhotoAiException("slow", offline = true, slow = true), strong = false))
        assertTrue(FoodPhotoAi.shouldTryOther(PhotoAiException("busy", busy = true), strong = false))
        assertTrue(FoodPhotoAi.shouldTryOther(PhotoAiException("5xx", server = true), strong = false))
        assertFalse(FoodPhotoAi.shouldTryOther(PhotoAiException("no internet", offline = true), strong = true))
        assertFalse(FoodPhotoAi.shouldTryOther(PhotoAiException("bad key"), strong = true))
    }

    @Test fun noteToolsAreKnownAndLabelled() {
        assertTrue("about_add" in AgentRules.TOOL_NAMES && "about_delete" in AgentRules.TOOL_NAMES)
        assertTrue(AgentRules.isDestructive("about_delete"))
        assertFalse(AgentRules.isDestructive("about_add"))
        assertEquals("Remember about you", AgentRules.describe("about_add", org.json.JSONObject()))
    }
}
