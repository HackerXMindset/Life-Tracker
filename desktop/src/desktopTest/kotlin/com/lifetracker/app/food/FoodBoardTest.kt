package com.lifetracker.app.food

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.lifetracker.app.data.CategoryEntity
import com.lifetracker.app.data.FastMath
import com.lifetracker.app.data.FoodRef
import com.lifetracker.app.data.FoodSource
import com.lifetracker.app.data.KairosDatabase
import com.lifetracker.app.data.KairosDb
import com.lifetracker.app.data.NutrientMath
import com.lifetracker.app.data.SavedMealItem
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class FoodBoardTest {
    private val today = LocalDate.of(2026, 12, 23)

    private fun board(db: KairosDatabase) = FoodBoard(db.foodDao(), db.foodExtrasDao()) { LocalDateTime.of(2026, 12, 23, 13, 15) }

    private fun withBoard(block: suspend (FoodBoard, KairosDatabase) -> Unit) {
        val file = File.createTempFile("food", ".db")
        val db = KairosDb.open(file)
        try {
            runBlocking { block(board(db), db) }
        } finally {
            db.close()
            file.delete()
        }
    }

    private suspend fun FoodBoard.day(date: LocalDate = today) = watchDay(date).first()

    private suspend fun FoodBoard.first(query: String) = search(FoodAssets.library, watchShelf().first(), query).first()

    @Test
    fun theWholeFoodListIsPackedAndOtherNamesFindAFood() {
        val library = FoodAssets.library
        assertTrue(library.foods.size > 5000, "${library.foods.size}")
        assertTrue(library.dishes.isNotEmpty())
        assertTrue(library.search("chapati").any { "roti" in it.name.lowercase() })
        assertNotNull(library.foods.firstNotNullOfOrNull { FoodAssets.bytes(it.photoAsset) })
    }

    @Test
    fun aFoodIsLoggedChangedDeletedAndBroughtBack() = withBoard { board, _ ->
        val banana = board.first("banana")
        val meal = board.log(banana, 200.0, "lunch", today)
        assertEquals(banana.per100.kcal * 2, board.day().eaten.kcal, 0.01)
        assertEquals(13 * 60 + 15, meal.minuteOfDay)

        board.change(meal, 100.0, "snack")
        assertEquals(banana.per100.kcal, board.day().eaten.kcal, 0.01)
        val changed = board.day().meals.single()
        board.delete(changed)
        assertTrue(board.day().meals.isEmpty())
        board.restore(changed)
        assertEquals("snack", board.day().meals.single().mealType)
    }

    @Test
    fun quickAddKeepsAFoodOnlyWhenAsked() = withBoard { board, db ->
        assertNull(board.quickAdd("  ", 0.0, 100.0, 0.0, 0.0, 0.0, "lunch", today, true))
        val once = assertNotNull(board.quickAdd("Office cake", 0.0, 300.0, 4.0, 40.0, 12.0, "snack", today, false))
        assertEquals("", once.foodId)
        assertTrue(db.foodDao().allFoods().isEmpty())
        val kept = assertNotNull(board.quickAdd("Mum's ladoo", 40.0, 180.0, 3.0, 20.0, 9.0, "snack", today, true))
        assertTrue(FoodRef.isMine(kept.foodId))
        assertEquals(480.0, board.day().eaten.kcal, 0.01)
        val found = board.first("ladoo")
        assertEquals("Mum's ladoo", found.name)
        assertEquals(40.0, found.portionGrams)
        board.forget(found.ref)
        assertTrue(board.watchShelf().first().own.isEmpty())
    }

    @Test
    fun waterNeverGoesBelowNothingAndGoalsCarryForward() = withBoard { board, _ ->
        board.water(today, -250)
        assertEquals(0, board.day().waterMl)
        board.water(today, 250)
        board.water(today, 250)
        assertEquals(500, board.day().waterMl)

        assertNull(board.day().goal)
        board.setGoal(today, 2000.0, 100.0, 250.0, 60.0)
        assertEquals(2000.0, board.day(today.plusDays(3)).goal?.kcal)
        assertNull(board.day(today.minusDays(1)).goal)
    }

    @Test
    fun aDishIsLoggedAsItsParts() = withBoard { board, _ ->
        val dish = FoodAssets.library.dishes.first()
        val meals = board.logDish(FoodAssets.library, dish, "dinner", today)
        assertTrue(meals.isNotEmpty())
        assertEquals(meals.size, board.day().meals.size)
    }

    @Test
    fun aSavedMealAddsItsFoodsAgain() = withBoard { board, _ ->
        val meal = board.log(board.first("banana"), 120.0, "breakfast", today)
        assertNull(board.saveAs(" ", listOf(meal)))
        val saved = assertNotNull(board.saveAs("Usual", listOf(meal)))
        val again = board.logSaved(saved, "snack", today)
        assertEquals(meal.kcal, again.single().kcal, 0.01)
        assertEquals(2, board.day().meals.size)
        board.forgetSaved(saved.id)
        assertTrue(board.watchSaved().first().isEmpty())
    }

    @Test
    fun vitaminsAreCountedAndYourChoicesSurviveASecondStart() = withBoard { board, _ ->
        board.seedNutrients()
        val iron = board.watchNutrients().first().first { it.id == "iron" }
        board.changeNutrient(iron, target = 8.0)
        board.seedNutrients()
        assertEquals(8.0, board.watchNutrients().first().first { it.id == "iron" }.target)

        board.log(board.first("banana"), 200.0, "lunch", today)
        val totals = NutrientMath.dayTotals(board.day().meals)
        assertTrue((totals["potassium"] ?: 0.0) > 100, "$totals")
    }

    @Test
    fun weightSupplementsAndFastsAreKept() = withBoard { board, _ ->
        board.weigh(today, 70.0)
        board.weigh(today, 69.5)
        assertEquals(listOf(69.5), board.watchWeights().first().map { it.kg })

        board.addSupplement("Creatine", "5 g", 0)
        val creatine = board.watchSupplements().first().single()
        board.take(creatine, today, true)
        assertEquals(creatine.id, board.watchTaken(today).first().single().supplementId)
        board.removeSupplement(creatine)
        assertTrue(board.watchTaken(today).first().isEmpty())

        board.endFast(board.nowMs() - 16 * 3_600_000L, 16)
        assertTrue(FastMath.reached(board.watchFasts().first().single()))
        board.endFast(0, 16)
        assertEquals(1, board.watchFasts().first().size)
    }

    @Test
    fun aBatchIsEatenByTheGramAndCanBePutBack() = withBoard { board, _ ->
        val rice = SavedMealItem.of(board.log(board.first("banana"), 300.0, "lunch", today))
        board.delete(board.day().meals.single())
        assertNull(board.saveBatch(null, "Pot", emptyList(), 0.0, 4))
        val pot = assertNotNull(board.saveBatch(null, "Pot", listOf(rice), 600.0, 4))
        assertEquals(600.0, pot.leftGrams)

        val meal = assertNotNull(board.eatFromBatch(pot, 150.0, "dinner", today))
        assertEquals(rice.kcal / 4, meal.kcal, 0.01)
        assertEquals(450.0, board.watchBatches().first().single().leftGrams)
        board.putBack(pot, meal)
        assertTrue(board.day().meals.isEmpty())
        assertEquals(600.0, board.watchBatches().first().single().leftGrams)

        // Twice the cooked weight, same share left.
        val started = pot.copy(leftGrams = 300.0)
        assertEquals(600.0, assertNotNull(board.saveBatch(started, "Pot", listOf(rice), 1200.0, 4)).leftGrams)
    }

    @Test
    fun aPlanFillsOnlyTheEmptyMeals() = withBoard { board, _ ->
        val banana = board.first("banana")
        board.log(banana, 100.0, "breakfast", today)
        board.log(banana, 100.0, "dinner", today)
        val plan = assertNotNull(board.planFromDay("Usual day", board.day().meals))

        val tomorrow = today.plusDays(1)
        board.log(banana, 50.0, "dinner", tomorrow)
        assertEquals(listOf("breakfast"), board.logPlan(plan, tomorrow).map { it.mealType })
        assertTrue(board.logPlan(plan, tomorrow).isEmpty())
        board.removePlan(plan.id)
        assertTrue(board.watchPlans().first().isEmpty())
    }

    @Test
    fun aBarcodeIsReadAndKeptOnlyWhenAsked() = withBoard { board, db ->
        val answer = """{"status":1,"product":{"product_name":"Biscuit","brands":"Acme","serving_quantity":"30",
            "nutriments":{"energy-kcal_100g":480,"proteins_100g":6,"salt_100g":1.0}}}"""
        val asked = mutableListOf<String>()
        val online = OnlineFood { url -> asked += url; 200 to answer }
        val food = board.packaged(assertNotNull(online.lookup("890 1063-02")))
        assertTrue("/product/890106302.json" in asked.single())
        assertEquals("Acme Biscuit", food.name)
        assertEquals(30.0, food.startAmount)

        val once = board.logPackaged(food, 30.0, "snack", today, false)
        assertEquals(144.0, once.kcal, 0.01)
        assertEquals("", once.foodId)
        assertEquals(FoodSource.BARCODE, FoodSource.kind(once.source))
        assertTrue(db.foodDao().allFoods().isEmpty())
        val kept = board.logPackaged(food, 30.0, "snack", today, true)
        assertEquals(kept.foodId, db.foodDao().allFoods().single().id)

        assertNull(OnlineFood { 404 to "" }.lookup("123456"))
        assertFailsWith<OnlineFoodException> { OnlineFood { 500 to "" }.lookup("123456") }
        assertFailsWith<OnlineFoodException> { OnlineFood { throw IOException("offline") }.search("biscuit") }
        assertFailsWith<OnlineFoodException> { online.lookup("12") }
    }

    /** A kairos.db from before Food keeps what is in it and gets the new tables. Room checks them against the phone's. */
    @Test
    fun anOlderDatabaseIsUpgradedInPlace() {
        val file = File.createTempFile("upgrade", ".db")
        try {
            var db = KairosDb.open(file)
            runBlocking { db.habitDao().upsertCategories(listOf(CategoryEntity("c1", "Mind", 0, 0))) }
            db.close()
            val connection = BundledSQLiteDriver().open(file.absolutePath)
            listOf(
                "meals", "foods", "food_favourites", "saved_meals", "food_goals", "water_log", "nutrients", "food_nutrients",
                "supplements", "supplement_taken", "weights", "fasts", "batches", "meal_plans", "food_trackers", "tracker_events",
            )
                .forEach { connection.execSQL("DROP TABLE `$it`") }
            connection.execSQL("PRAGMA user_version = 1")
            connection.close()

            db = KairosDb.open(file)
            runBlocking {
                assertEquals(listOf("Mind"), db.habitDao().allCategories().map { it.name })
                board(db).water(today, 250)
                assertEquals(250, board(db).day().waterMl)
                assertTrue(db.foodDao().allNutrients().isEmpty())
            }
            db.close()
        } finally {
            file.delete()
        }
    }
}
