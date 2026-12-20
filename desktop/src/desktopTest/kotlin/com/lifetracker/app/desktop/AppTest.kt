package com.lifetracker.app.desktop

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class AppTest {
    @Test
    fun theWindowShowsTheAppName() = runComposeUiTest {
        setContent { App() }
        onNodeWithText("Kairos").assertExists()
        onNodeWithText("Windows version ${AppInfo.VERSION}").assertExists()
    }

    @Test
    fun theTitleIsTheName() {
        assertEquals("Kairos", AppInfo.WINDOW_TITLE)
    }
}
