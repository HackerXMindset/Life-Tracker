package com.lifetracker.app.desktop

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import com.lifetracker.app.ui.theme.KairosTheme
import com.lifetracker.app.ui.theme.ThemeMode
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class PrivacyCardTest {
    private val asked = mutableListOf<Pair<LocalDate, LocalDate>>()

    private fun ComposeUiTest.show() {
        setContent {
            KairosTheme(ThemeMode.Light) {
                PrivacyCard(true, "C:\\Kairos", { a, b -> asked += a to b; 3 }, today = { LocalDate.of(2026, 12, 23) })
            }
        }
    }

    private fun ComposeUiTest.dates(from: String, to: String) {
        onNodeWithTag("erase-from").performTextInput(from)
        onNodeWithTag("erase-to").performTextInput(to)
        onNodeWithTag("erase-ask").performClick()
        waitForIdle()
    }

    @Test
    fun nothingIsDeletedBeforeTheSecondPress() = runComposeUiTest {
        show()
        onNodeWithTag("data-folder").assertTextEquals("C:\\Kairos")
        dates("2026-12-01", "2026-12-02")
        onNodeWithTag("erase-question").assertExists()
        assertEquals(emptyList(), asked)
        onNodeWithTag("erase-yes").performClick()
        waitForIdle()
        assertEquals(listOf(LocalDate.of(2026, 12, 1) to LocalDate.of(2026, 12, 2)), asked.toList())
        onNodeWithTag("erase-result").assertTextEquals("Deleted 3 records.")
    }

    @Test
    fun keepingThemDeletesNothing() = runComposeUiTest {
        show()
        dates("2026-12-01", "2026-12-02")
        onNodeWithTag("erase-no").performClick()
        waitForIdle()
        onNodeWithTag("erase-question").assertDoesNotExist()
        assertEquals(emptyList(), asked)
    }

    @Test
    fun datesThatMakeNoSenseAreTurnedDown() = runComposeUiTest {
        show()
        dates("2026-12-20", "2027-01-01")
        onNodeWithTag("erase-question").assertDoesNotExist()
        onNodeWithTag("erase-result").assertExists()
        assertEquals(emptyList(), asked)
    }
}
