package com.lifetracker.app.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The calories of an AI-read meal come from the food database; the AI's own numbers are kept only where nothing safe matches. */
class FoodGroundingTest {
    private val assets = File("src/main/assets/food")
    private val lib: FoodLibraryData by lazy {
        FoodLibrary.parse(
            FoodLibrary.join(
                File(assets, "foods.tsv").readText(), File(assets, "foods-india.tsv").readText(),
                File(assets, "foods-ifct.tsv").readText(), File(assets, "foods-indb.tsv").readText(), File(assets, "foods-usda.tsv").readText(),
            ),
            File(assets, "dishes.tsv").readText(),
            FoodLibrary.join(File(assets, "micro.tsv").readText(), File(assets, "micro-indb.tsv").readText(), File(assets, "micro-usda.tsv").readText()),
            File(assets, "aliases.tsv").readText(),
        )
    }

    private fun meal(vararg items: PhotoItem, total: Double = items.sumOf { it.kcal }) = PhotoFood(
        name = "meal", servingGrams = items.sumOf { it.grams }, kcal = total, protein = 10.0, carbs = 50.0, fat = 8.0,
        fiber = 4.0, sugar = 2.0, sodiumMg = 300.0, sat = 1.0, mono = 1.0, poly = 1.0, drink = false,
        ingredients = emptyList(), weightGuessed = false, items = items.toList(),
    )

    private fun item(name: String, grams: Double, kcal: Double, dbId: String = "") = PhotoItem(name, grams, kcal, 3.0, 30.0, 2.0, dbId = dbId)

    @Test
    fun aFoundFoodTakesItsCaloriesFromTheDatabaseAndAnUnknownOneKeepsTheAis() {
        val out = FoodGrounding.ground(meal(item("Roti", 80.0, 240.0), item("Zzyzx chutney", 50.0, 60.0)), lib)
        val roti = out.items[0]
        assertTrue(roti.fromDb)
        val db = lib.food(roti.dbId)!!
        assertEquals(db.per100.kcal * 0.8, roti.kcal, 1e-6)
        assertFalse(db.approx)
        assertFalse(out.items[1].fromDb)
        assertEquals(60.0, out.items[1].kcal, 1e-9)
        assertEquals(roti.kcal + 60.0, out.kcal, 1e-6)
        assertTrue(out.dbShare > 0.5 && out.dbShare < 1.0)
        assertFalse(out.fromDatabase)
    }

    @Test
    fun cookedRiceIsNeverReadFromARawRiceRow() {
        val out = FoodGrounding.ground(meal(item("Boiled rice", 150.0, 195.0)), lib)
        val got = out.items[0]
        assertTrue(got.fromDb)
        assertFalse(got.dbId.startsWith("ifct-"))
        assertTrue("${got.dbId} ${got.kcal}", got.kcal in 100.0..260.0)

        val plain = FoodGrounding.ground(meal(item("Rice", 150.0, 195.0)), lib).items[0]
        assertTrue(plain.fromDb)
        assertFalse(plain.dbId.startsWith("ifct-"))
        assertTrue("${plain.dbId} ${plain.kcal}", plain.kcal in 100.0..260.0)
    }

    @Test
    fun aDatabaseNumberFarFromWhatTheAiSawIsNotTrusted() {
        // The databank's boiled egg is spread over a lot of cooking water: far less than the 78 kcal an egg really has.
        val food = meal(item("Boiled egg", 50.0, 78.0))
        assertSame(food, FoodGrounding.ground(food, lib))
    }

    @Test
    fun nothingFoundMeansTheAiNumbersStayAsTheyWere() {
        val food = meal(item("Zzyzx surprise", 100.0, 300.0))
        assertSame(food, FoodGrounding.ground(food, lib))
    }

    @Test
    fun aHandEstimatedRecipeIsNotCalledDatabase() {
        val food = meal(item("Chicken biryani", 250.0, 450.0))
        val out = FoodGrounding.ground(food, lib)
        out.items.forEach { assertFalse(it.fromDb && lib.food(it.dbId)!!.approx) }
    }

    @Test
    fun theAisOwnPickFromTheShortlistIsUsedWhenItExists() {
        val picked = FoodGrounding.ground(meal(item("Something odd", 80.0, 240.0, dbId = "indb-asc096")), lib).items[0]
        assertTrue(picked.fromDb)
        assertEquals("indb-asc096", picked.dbId)
        assertEquals(lib.food("indb-asc096")!!.per100.kcal * 0.8, picked.kcal, 1e-6)
        // An id that is not in the list is ignored.
        val bogus = FoodGrounding.ground(meal(item("Something odd", 80.0, 240.0, dbId = "nope")), lib)
        assertFalse(bogus.items[0].fromDb)
    }

    @Test
    fun oneFoodWithoutItemsIsGroundedToo() {
        val banana = PhotoFood(
            name = "Banana", servingGrams = 118.0, kcal = 105.0, protein = 1.3, carbs = 27.0, fat = 0.4, fiber = 3.1, sugar = 14.0, sodiumMg = 1.0,
            sat = 0.0, mono = 0.0, poly = 0.0, drink = false, ingredients = emptyList(), weightGuessed = false,
        )
        val out = FoodGrounding.ground(banana, lib)
        assertTrue(out.fromDatabase)
        assertEquals(1.0, out.dbShare, 1e-9)
        assertEquals(lib.food("banana")!!.per100.kcal * 1.18, out.kcal, 1e-6)
        assertTrue(out.items.isEmpty())
    }

    @Test
    fun theCookingOilOfADatabaseDishIsNotCountedAgain() {
        val out = FoodGrounding.ground(meal(item("Roti", 80.0, 240.0)).copy(cookingFatG = 10.0), lib)
        assertEquals(0.0, out.cookingFatG, 1e-9)
    }

    @Test
    fun theShortlistNamesRealFoodsAndMarksRawOnes() {
        val block = FoodGrounding.promptBlock("I had 2 roti and rice", lib)
        assertTrue(block.contains("FOOD DATABASE"))
        assertTrue(block.contains(" kcal | P "))
        assertTrue(block.contains("per 100 g"))
        assertTrue(block.contains("[raw]"))
        assertEquals("", FoodGrounding.promptBlock("zzyzx qqqq", lib))
        FoodGrounding.shortlist("I had 2 roti and rice", lib).forEach { assertNotNull(lib.food(it.id)) }
    }

    @Test
    fun wordsDropNumbersFillerAndPlurals() {
        assertEquals(listOf("roti", "dal"), FoodGrounding.words("3 Rotis with Dal"))
    }

    @Test
    fun aMealGroundedEntirelyIsTaggedAsDatabase() {
        assertEquals("Food database numbers; the AI chose the foods and amounts", FoodSource.label(FoodSource.tag(FoodSource.DATABASE, false)))
        assertFalse(FoodSource.isGuess(FoodSource.tag(FoodSource.DATABASE, false)))
    }

    private fun eaten(n: Int, food: LibraryFood, type: String) =
        (1..n).map { MealEntity("${food.id}-$type-$it", "2026-12-0$it", 600, type, food.name, 100.0, 100.0, 1.0, 1.0, 1.0, "t", "", food.ref) }

    @Test
    fun habitFoodsAreTheOnesEatenMostAtThisMealAndNeverEstimatedRows() {
        val a = lib.foods.first { !it.approx && it.id.startsWith("indb-") }
        val b = lib.foods.first { !it.approx && it.id.startsWith("sr-") }
        val c = lib.foods.first { it.approx }
        val meals = eaten(2, a, "lunch") + eaten(5, b, "snack") + eaten(9, c, "lunch") +
            MealEntity("x", "2026-12-01", 600, "lunch", "Own", 100.0, 100.0, 1.0, 1.0, 1.0, "t", "", "m:own")
        assertEquals(listOf(a.id, b.id), FoodGrounding.habitList(meals, lib, "lunch").map { it.id })
        assertEquals(listOf(b.id, a.id), FoodGrounding.habitList(meals, lib, "snack").map { it.id })
        assertEquals(1, FoodGrounding.habitList(meals, lib, "lunch", limit = 1).size)
        assertTrue(FoodGrounding.habitList(emptyList(), lib, "lunch").isEmpty())
    }

    @Test
    fun aPhotoWithNoNoteStillGetsTheHabitFoodsInThePrompt() {
        val a = lib.foods.first { !it.approx && it.id.startsWith("indb-") }
        assertEquals("", FoodGrounding.promptBlock("", lib))
        val block = FoodGrounding.promptBlock("", lib, listOf(a))
        assertTrue(block.contains("${a.id} | ${a.name}"))
        assertTrue(block.contains(" *"))
        assertTrue(block.contains("marked * are ones this person eats often"))
        // With a note the foods that match it come first, and a habit food that also matches is listed once.
        val withNote = FoodGrounding.promptBlock("chapati", lib, listOf(a))
        assertEquals(1, withNote.lines().count { it.startsWith("${a.id} |") })
        assertTrue(!FoodGrounding.promptBlock("chapati", lib).contains("marked *"))
    }

    @Test
    fun everyPromptLineHasTheMacrosAndTheUsualServing() {
        val shahi = lib.food("indb-asc221")!!
        val line = FoodGrounding.line(shahi)
        assertTrue(line, line.startsWith("indb-asc221 | Shahi paneer | 156 kcal | P "))
        assertTrue(line, line.contains(" F ") && line.contains(" fibre ") && line.contains("per 100 g"))
        assertTrue(line, Regex(""" \| 1 \w+ = \d+ g$""").containsMatchIn(line))
        val sh = FoodGrounding.shortlist("shahi paneer", lib)
        assertEquals("indb-asc221", sh.first().id)
        assertTrue(sh.size > 5 && sh.size <= FoodGrounding.SHORTLIST_MAX)
    }

    @Test
    fun mealNamesFollowTheHour() {
        assertEquals("breakfast", FoodGrounding.mealAt(8))
        assertEquals("lunch", FoodGrounding.mealAt(13))
        assertEquals("snack", FoodGrounding.mealAt(17))
        assertEquals("dinner", FoodGrounding.mealAt(21))
        assertEquals("dinner", FoodGrounding.mealAt(2))
    }

    @Test
    fun usdaRowsThatSayRawAreNotUsedForCookedOrPlainMeat() {
        val rawRice = lib.food("sr-168877")!! // Rice, white, long-grain, regular, raw, enriched
        val cookedRice = lib.food("sr-168878")!! // Rice, white, long-grain, regular, enriched, cooked
        assertTrue(FoodGrounding.isRawUsda(rawRice))
        assertFalse(FoodGrounding.isRawUsda(cookedRice))
        assertTrue(FoodGrounding.line(rawRice).contains("[raw]"))
        assertFalse(FoodGrounding.line(cookedRice).contains("[raw]"))
        for (name in listOf("boiled rice", "cooked rice", "rice", "chicken breast", "grilled chicken", "fried fish", "mutton", "beef steak", "prawns")) {
            val m = FoodGrounding.match(name, lib)
            assertTrue("$name -> ${m?.id} ${m?.name}", m == null || !FoodGrounding.isRawUsda(m))
        }
        // when the AI says raw, a USDA row that says cooked is not taken
        for (name in listOf("raw rice", "raw chicken breast")) {
            val m = FoodGrounding.match(name, lib)
            assertTrue("$name -> ${m?.id} ${m?.name}", m == null || !((m.id.startsWith("sr-") || m.id.startsWith("fndds-")) && m.name.contains("cooked", ignoreCase = true)))
        }
        // foods that are eaten as they are are still found from a raw row
        assertNotNull(FoodGrounding.match("apple", lib))
        assertNotNull(FoodGrounding.match("cucumber", lib))
    }
}
