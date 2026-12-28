package com.lifetracker.app.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import com.lifetracker.app.data.KairosDb
import com.lifetracker.app.money.MoneyBoard
import com.lifetracker.app.ui.theme.KairosTheme
import com.lifetracker.app.ui.theme.ThemeMode
import java.io.File
import java.time.LocalDate
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class MoneyScreenTest {
    private fun ComposeUiTest.appears(tag: String) =
        waitUntil(timeoutMillis = 20_000) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    private fun ComposeUiTest.click(tag: String) {
        appears(tag)
        onNodeWithTag(tag).performScrollTo().performClick()
    }

    private fun ComposeUiTest.type(tag: String, words: String) {
        appears(tag)
        onNodeWithTag(tag).performScrollTo().performTextInput(words)
    }

    private fun ComposeUiTest.says(tag: String, words: String) =
        waitUntil(timeoutMillis = 20_000) { runCatching { onNodeWithTag(tag).assertTextContains(words, substring = true) }.isSuccess }

    @Test
    fun spendingIsAddedCountedTakenBackAndAQuickButtonLogs() {
        val file = File.createTempFile("moneyscreen", ".db")
        val db = KairosDb.open(file)
        try {
            val board = MoneyBoard(db.moneyDao()) { LocalDate.of(2026, 12, 28) }
            runComposeUiTest {
                setContent {
                    var view by remember { mutableStateOf(MoneyView(startingBalance = 1000.0)) }
                    KairosTheme(ThemeMode.Light) {
                        Column(Modifier.verticalScroll(rememberScrollState())) { MoneyScreen(board, settings = view, onSettings = { view = it }) }
                    }
                }
                says("money-balance", "₹1,000")
                type("entry-amount", "45+30")
                click("entry-cat-Food")
                type("entry-name", "Poha")
                click("entry-save")
                appears("money-entry-Poha")
                says("money-balance", "₹925")
                says("money-totals", "Spent ₹75")

                click("money-undo")
                says("money-balance", "₹1,000")

                click("item-new-quick")
                type("item-name", "Lassi")
                type("item-amount", "40")
                click("item-cat-Food")
                click("item-save")
                // "Log it once now" is on to start with.
                says("money-balance", "₹960")
                click("quick-Lassi")
                says("money-balance", "₹920")
            }
        } finally {
            db.close()
            file.delete()
        }
    }
}
