package com.lifetracker.app.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.performTextReplacement
import kotlin.test.assertEquals
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import com.lifetracker.app.data.KairosDb
import com.lifetracker.app.food.FoodAi
import com.lifetracker.app.food.FoodBoard
import com.lifetracker.app.food.OnlineFood
import com.lifetracker.app.food.geminiAnswer
import com.lifetracker.app.food.testStore
import com.lifetracker.app.ui.theme.KairosTheme
import com.lifetracker.app.ui.theme.ThemeMode
import java.io.File
import java.time.LocalDateTime
import kotlin.test.Test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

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
            val board = FoodBoard(db.foodDao(), db.foodExtrasDao()) { LocalDateTime.of(2026, 12, 23, 13, 0) }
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

    @Test
    fun aMealIsSavedAndASupplementTicked() {
        val file = File.createTempFile("foodmore", ".db")
        val db = KairosDb.open(file)
        try {
            val board = FoodBoard(db.foodDao(), db.foodExtrasDao()) { LocalDateTime.of(2026, 12, 23, 13, 0) }
            runBlocking {
                board.quickAdd("Poha", 0.0, 250.0, 5.0, 40.0, 6.0, "lunch", board.today(), false)
                board.addSupplement("Creatine", "5 g", 0)
            }
            runComposeUiTest {
                setContent {
                    KairosTheme(ThemeMode.Light) {
                        Column(Modifier.verticalScroll(rememberScrollState())) { FoodScreen(board) }
                    }
                }
                click("meal-keep-lunch")
                onNodeWithTag("keep-name").performScrollTo().performTextInput("Usual")
                click("keep-save")
                click("saved-Usual")
                says("food-kcal", "500 kcal")
                click("supp-Creatine")
                waitUntil(timeoutMillis = 20_000) { runBlocking { board.watchTaken(board.today()).first().size == 1 } }
            }
        } finally {
            db.close()
            file.delete()
        }
    }

    @Test
    fun aPackagedFoodIsFoundByNameAndAdded() {
        val file = File.createTempFile("foodpack", ".db")
        val db = KairosDb.open(file)
        try {
            val board = FoodBoard(db.foodDao(), db.foodExtrasDao()) { LocalDateTime.of(2026, 12, 23, 13, 0) }
            val online = OnlineFood { url ->
                200 to if ("search" in url) {
                    """{"products":[{"code":"8901063","product_name":"Biscuit","nutriments":{"energy-kcal_100g":480}}]}"""
                } else {
                    """{"status":1,"product":{"product_name":"Biscuit","nutriments":{"energy-kcal_100g":480}}}"""
                }
            }
            runComposeUiTest {
                setContent {
                    KairosTheme(ThemeMode.Light) {
                        Column(Modifier.verticalScroll(rememberScrollState())) { FoodScreen(board, online = online) }
                    }
                }
                click("food-packaged")
                onNodeWithTag("packaged-words").performScrollTo().performTextInput("biscuit")
                click("packaged-find")
                click("hit-8901063")
                click("food-add")
                appears("meal-Biscuit")
                says("food-kcal", "480 kcal")
                click("plan-keep")
                onNodeWithTag("plan-name").performScrollTo().performTextInput("Usual")
                click("plan-save")
                click("plan-log-Usual")
                appears("plan-said")
            }
        } finally {
            db.close()
            file.delete()
        }
    }

    @Test
    fun foodGoalsCanBeSetOnTheSettingsPage() {
        val file = File.createTempFile("foodsettings", ".db")
        val db = KairosDb.open(file)
        try {
            val board = FoodBoard(db.foodDao(), db.foodExtrasDao()) { LocalDateTime.of(2026, 12, 23, 13, 0) }
            var latest = DesktopPrefs()
            runComposeUiTest {
                setContent {
                    var prefs by remember { mutableStateOf(DesktopPrefs()) }
                    App(prefs, { prefs = it; latest = it }, food = board)
                }
                onNodeWithTag("tab-Settings").performClick()
                onNodeWithTag("settings-Goals").performClick()
                appears("set-food-save")
                onNodeWithTag("set-kcal").performScrollTo().performTextInput("2100")
                onNodeWithTag("set-water").performScrollTo().performTextReplacement("2500")
                onNodeWithTag("set-food-save").performScrollTo().performClick()
                waitUntil(timeoutMillis = 20_000) { runBlocking { board.watchDay(board.today()).first().goal?.kcal } == 2100.0 }
            }
            assertEquals(2500, latest.waterGoalMl)
        } finally {
            db.close()
            file.delete()
        }
    }

    @Test
    fun withTheAiSwitchedOffThereIsNothingToDescribeWith() {
        val file = File.createTempFile("foodnoai", ".db")
        val db = KairosDb.open(file)
        try {
            val board = FoodBoard(db.foodDao(), db.foodExtrasDao()) { LocalDateTime.of(2026, 12, 23, 13, 0) }
            runComposeUiTest {
                setContent {
                    KairosTheme(ThemeMode.Light) {
                        Column(Modifier.verticalScroll(rememberScrollState())) { FoodScreen(board, aiOn = false) }
                    }
                }
                says("food-kcal", "0 kcal")
                onNodeWithTag("food-quick").assertExists()
                onNodeWithTag("food-describe").assertDoesNotExist()
            }
        } finally {
            db.close()
            file.delete()
        }
    }

    @Test
    fun aDescribedMealIsReadCheckedAndAdded() {
        val file = File.createTempFile("foodai", ".db")
        val dir = java.nio.file.Files.createTempDirectory("foodaikeys").toFile()
        val db = KairosDb.open(file)
        try {
            com.lifetracker.app.data.AiHealth.clear()
            val board = FoodBoard(db.foodDao(), db.foodExtrasDao()) { LocalDateTime.of(2026, 12, 23, 13, 0) }
            val ai = FoodAi(testStore(dir), { 200 to geminiAnswer("2 rotis", Triple("Roti", 80, 240)) })
            runComposeUiTest {
                setContent {
                    KairosTheme(ThemeMode.Light) {
                        Column(Modifier.verticalScroll(rememberScrollState())) { FoodScreen(board, ai = ai) }
                    }
                }
                click("food-describe")
                onNodeWithTag("ai-key").performScrollTo().performTextInput("my-test-key")
                click("ai-key-add")
                onNodeWithTag("ai-words").performScrollTo().performTextInput("2 rotis")
                // The button wakes up once the food list has loaded.
                waitUntil(timeoutMillis = 20_000) { runCatching { onNodeWithTag("ai-read").assertIsEnabled() }.isSuccess }
                click("ai-read")
                says("ai-source", "food database")
                click("ai-add")
                appears("meal-2 rotis")
                runBlocking { kotlin.test.assertEquals("db", db.foodDao().recentMealsNow().single().source) }
            }
        } finally {
            db.close()
            file.delete()
            dir.deleteRecursively()
        }
    }
}
