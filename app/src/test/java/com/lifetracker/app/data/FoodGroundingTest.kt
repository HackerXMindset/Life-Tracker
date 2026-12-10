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
        assertTrue(block.contains("kcal per 100 g"))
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
}
