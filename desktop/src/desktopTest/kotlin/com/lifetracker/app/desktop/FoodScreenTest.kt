package com.lifetracker.app.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.lifetracker.app.food.FoodBoard
import com.lifetracker.app.ui.theme.KairosTheme
import com.lifetracker.app.ui.theme.ThemeMode
import java.io.File
import java.time.LocalDateTime
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class FoodScreenTest {
    private fun ComposeUiTest.appears(tag: String) =
        waitUntil(timeoutMillis = 20_000) { onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    private fun ComposeUiTest.click(tag: String) {
        appears(tag)
        onNodeWithTag(tag).performScrollTo().performClick()
    }

    private fun ComposeUiTest.says(tag: String, words: String) =
        waitUntil(timeoutMillis = 20_000) { runCatching { onNodeWithTag(tag).assertTextContains(words, substring = true) }.isSuccess }

    @Test
    fun aTypedFoodIsAddedToTheDayAndWaterCounts() {
        val file = File.createTempFile("foodscreen", ".db")
        val db = KairosDb.open(file)
        try {
            val board = FoodBoard(db.foodDao()) { LocalDateTime.of(2026, 12, 23, 13, 0) }
            runComposeUiTest {
                setContent {
                    KairosTheme(ThemeMode.Light) {
                        Column(Modifier.verticalScroll(rememberScrollState())) { FoodScreen(board) }
                    }
                }
                says("food-kcal", "0 kcal")
                click("food-quick")
                onNodeWithTag("quick-name").performScrollTo().performTextInput("Poha")
                onNodeWithTag("quick-kcal").performScrollTo().performTextInput("250")
                click("quick-add")
                appears("meal-Poha")
                says("food-kcal", "250 kcal")
                says("food-total-lunch", "250 kcal")

                click("food-quick")
                onNodeWithTag("food-search").performScrollTo().performTextInput("banana")
                waitUntil(timeoutMillis = 20_000) { onAllNodesWithTag("food-result-Poha").fetchSemanticsNodes().isEmpty() }
                click("water-add")
                says("food-water", "250 of 3000")

                click("meal-delete-Poha")
                appears("food-empty")
                click("food-undo")
                appears("meal-Poha")
            }
        } finally {
            db.close()
            file.delete()
        }
    }
}
