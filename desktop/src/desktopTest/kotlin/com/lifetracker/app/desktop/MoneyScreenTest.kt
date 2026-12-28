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

    @Test
    fun theOtherPagesShowTheSameMoneyAndSetBudgetsPeopleAndBooks() {
        val file = File.createTempFile("moneypages", ".db")
        val db = KairosDb.open(file)
        try {
            val board = MoneyBoard(db.moneyDao()) { LocalDate.of(2026, 12, 28) }
            runComposeUiTest {
                setContent {
                    var view by remember { mutableStateOf(MoneyView()) }
                    KairosTheme(ThemeMode.Light) {
                        Column(Modifier.verticalScroll(rememberScrollState())) { MoneyScreen(board, settings = view, onSettings = { view = it }) }
                    }
                }
                type("entry-amount", "250")
                click("entry-cat-Food")
                type("entry-name", "Thali")
                type("entry-person", "Maa")
                type("entry-tags", "lunch")
                click("entry-save")
                appears("money-entry-Thali")

                click("money-page-Stats")
                says("stats-title", "December 2026")
                says("stats-spent", "₹250")
                click("stats-back")
                says("stats-spent", "₹0")

                click("money-page-Calendar")
                says("calendar-month", "December 2026")
                click("calendar-2026-12-28")
                appears("money-entry-Thali")

                click("money-page-Budgets")
                type("budget-amount", "1000")
                click("budget-save")
                says("budget-total", "₹750 left")
                click("budget-cat-Food")
                type("budget-cat-amount", "200")
                click("budget-cat-save")
                says("budget-Food", "₹50 over")
                click("money-page-Entries")
                says("budget-strip", "₹750 left")

                click("money-page-People")
                says("person-Maa", "Spent ₹250")
                type("person-new", "Ravi")
                click("person-add")
                appears("person-Ravi")
                click("tag-lunch")
                appears("money-entry-Thali")

                click("money-page-Books")
                click("book-new")
                type("book-name", "Goa")
                click("book-save")
                says("book-balance-Goa", "₹0")
                says("money-book", "Goa")
                says("book-balance-Main", "250")
                click("money-page-Entries")
                says("money-totals", "Spent ₹0")
            }
        } finally {
            db.close()
            file.delete()
        }
    }
}
