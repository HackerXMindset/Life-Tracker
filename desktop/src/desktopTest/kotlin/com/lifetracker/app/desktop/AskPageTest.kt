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
            gather = { parts, _ -> gathered.add(parts); "RECORDS" },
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
        val desk = AskDesk(gather = { _, _ -> "" }, send = { error("must not send") }, company = { null })
        setContent { App(ask = desk) }
        onNodeWithTag("tab-Ask").performClick()
        onNodeWithTag("ask-box").performTextInput("anything")
        waitForIdle()
        onNodeWithTag("ask-note").assertTextContains("Add an AI key first", substring = true)
        onNodeWithTag("ask-send").assertIsNotEnabled()
    }
}
