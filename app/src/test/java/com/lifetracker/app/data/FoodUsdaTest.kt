package com.lifetracker.app.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The USDA FoodData Central foods (SR Legacy and FNDDS) that come with the app. */
class FoodUsdaTest {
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
    private val usda get() = lib.foods.filter { it.id.startsWith("sr-") || it.id.startsWith("fndds-") }

    @Test
    fun bothListsAreThere() {
        assertEquals(7756, usda.count { it.id.startsWith("sr-") })
        assertEquals(5403, usda.count { it.id.startsWith("fndds-") })
        assertEquals(usda.size, usda.map { it.id }.toSet().size)
    }

    @Test
    fun numbersAreTheDownloadsOwn() {
        val roll = lib.food("sr-167513")!! // Pillsbury cinnamon rolls with icing
        assertEquals(330.0, roll.per100.kcal, 0.5)
        assertEquals(44.0, roll.portionGrams, 0.5)
        val ice = lib.food("fndds-2705630")!! // Ice cream, vanilla
        assertEquals(207.0, ice.per100.kcal, 0.5)
        assertEquals(PortionKind.Cup, ice.portion)
        assertEquals(135.0, ice.portionGrams, 0.5)
        assertEquals("USDA FoodData Central, SR Legacy", roll.source)
        assertEquals("USDA FoodData Central, FNDDS 2021-2023", ice.source)
    }

    @Test
    fun noFoodHasImpossibleNumbers() {
        for (f in usda) {
            assertTrue("${f.id} kcal ${f.per100.kcal}", f.per100.kcal > 0 && f.per100.kcal <= FoodSanity.MAX_KCAL_100)
            if (f.portion != null) assertTrue("${f.id} serving ${f.portionGrams}", f.portionGrams in 1.0..1200.0)
        }
    }

    @Test
    fun theFoodsMadeForTheAppAndTheIndianDatabasesComeFirst() {
        val rice = lib.search("rice", null, 5)
        assertFalse(rice.first().id.startsWith("sr-") || rice.first().id.startsWith("fndds-"))
        val roti = lib.search("chapati", null, 3)
        assertTrue(roti.none { it.id.startsWith("sr-") || it.id.startsWith("fndds-") })
        // They are still found when asked for.
        assertTrue(lib.search("ice cream vanilla", null, 60).any { it.id.startsWith("fndds-") })
    }

    @Test
    fun vitaminsComeAlong() {
        val milk = lib.search("milk whole", null, 60).first { it.id.startsWith("sr-") }
        assertTrue(lib.microOf(milk.id)["calcium"]!! > 0)
    }
}
