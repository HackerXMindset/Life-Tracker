package com.lifetracker.app.desktop

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import com.lifetracker.app.ask.AskPart
import com.lifetracker.app.ask.Checked
import com.lifetracker.app.ask.Step
import com.lifetracker.app.ask.Undo
import com.lifetracker.app.data.AiProvider
import com.lifetracker.app.food.AiAnswer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class AskPageTest {
    @Test
    fun nothingIsSentUntilAskIsPressed() = runComposeUiTest {
        val gathered = mutableListOf<Set<AskPart>>()
        val sent = mutableListOf<String>()
        val desk = AskDesk(
            gather = { parts, _ -> gathered.add(parts); Gathered("RECORDS") },
            send = { sent.add(it); AiAnswer("Three hours.", AiProvider.GEMINI, "m") },
            company = { "Google" },
        )
        setContent { App(ask = desk) }
        onNodeWithTag("tab-Ask").performClick()
        onNodeWithTag("page-title").assertTextEquals("Ask")
        onNodeWithTag("ask-box").performTextInput("how long did I study?")
        onNodeWithTag("ask-preview").performScrollTo().performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("ask-records").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(sent.isEmpty())
        assertTrue(AskPart.Money !in gathered.single())

        onNodeWithTag("ask-send").performScrollTo().performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("ask-answer-0").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("ask-answer-0").assertTextEquals("Three hours.")
        assertEquals(1, sent.size)
        assertTrue("how long did I study?" in sent.single())
    }

    @Test
    fun withoutAKeyThereIsNothingToPress() = runComposeUiTest {
        val desk = AskDesk(gather = { _, _ -> Gathered("") }, send = { error("must not send") }, company = { null })
        setContent { App(ask = desk) }
        onNodeWithTag("tab-Ask").performClick()
        onNodeWithTag("ask-box").performTextInput("anything")
        waitForIdle()
        onNodeWithTag("ask-note").assertTextContains("Add an AI key first", substring = true)
        onNodeWithTag("ask-send").assertIsNotEnabled()
    }

    @Test
    fun nothingIsSavedUntilSaveAndItCanBeUndone() = runComposeUiTest {
        val done = mutableListOf<String>()
        fun step(name: String, destructive: Boolean = false) = Step(name, destructive) {
            done.add(name)
            val undo: Undo = { done.add("undo $name") }
            undo
        }
        val sent = mutableListOf<String>()
        val desk = AskDesk(
            gather = { _, _ -> Gathered("RECORDS") },
            send = {
                sent.add(it)
                AiAnswer("""{"reply":"I will add these.","actions":[{"tool":"water_add","args":{"ml":250}}]}""", AiProvider.GEMINI, "m")
            },
            company = { "Google" },
            check = { _, _, _ -> listOf(Checked(step("first")), Checked(step("second")), Checked(step("gone", true)), Checked(null, "No such habit.")) },
        )
        setContent { App(ask = desk) }
        onNodeWithTag("tab-Ask").performClick()
        onNodeWithTag("ask-box").performTextInput("add water")
        onNodeWithTag("ask-send").performScrollTo().performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithTag("ask-change-0-0").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("ask-answer-0").assertTextEquals("I will add these.")
        onNodeWithTag("ask-refused-0-3").assertTextContains("No such habit.", substring = true)
        assertTrue(done.isEmpty())

        // "Save all" leaves the deletion alone.
        onNodeWithTag("ask-save-all-0").performScrollTo().performClick()
        waitUntil(timeoutMillis = 5_000) { done.size == 2 }
        waitForIdle()
        assertEquals(listOf("first", "second"), done)

        onNodeWithTag("ask-undo-0-0").performScrollTo().performClick()
        waitUntil(timeoutMillis = 5_000) { done.size == 3 }
        assertEquals("undo first", done.last())
        onNodeWithTag("ask-skip-0-2").performScrollTo().performClick()
        waitForIdle()

        // A follow-up carries what became of each change.
        onNodeWithTag("ask-box").performScrollTo().performTextInput("again")
        onNodeWithTag("ask-send").performScrollTo().performClick()
        waitUntil(timeoutMillis = 5_000) { sent.size == 2 }
        assertTrue("[saved, then undone] first" in sent.last())
        assertTrue("[saved] second" in sent.last())
        assertTrue("[the person skipped this] gone" in sent.last())
    }
}
