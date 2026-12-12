package com.lifetracker.app.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The foods of the Food Composition Table for Pakistan that come with the app. */
class FoodPkTest {
    private val assets = File("src/main/assets/food")
    private val lib: FoodLibraryData by lazy {
        FoodLibrary.parse(
            FoodLibrary.join(
                File(assets, "foods.tsv").readText(), File(assets, "foods-india.tsv").readText(),
                File(assets, "foods-ifct.tsv").readText(), File(assets, "foods-indb.tsv").readText(), File(assets, "foods-usda.tsv").readText(),
                File(assets, "foods-pk.tsv").readText(),
            ),
            File(assets, "dishes.tsv").readText(),
            FoodLibrary.join(
                File(assets, "micro.tsv").readText(), File(assets, "micro-indb.tsv").readText(), File(assets, "micro-usda.tsv").readText(),
                File(assets, "micro-pk.tsv").readText(),
            ),
            File(assets, "aliases.tsv").readText(),
        )
    }
    private val pk get() = lib.foods.filter { it.id.startsWith("pk-") }

    @Test
    fun theTableIsThere() {
        // 198 foods in the book, four of which the book prints inconsistently and are left out.
        assertEquals(194, pk.size)
        assertEquals(pk.size, pk.map { it.id }.toSet().size)
        for (gone in listOf(43, 139, 146, 196)) assertNull("pk-$gone", lib.food("pk-$gone"))
        // the book prints these three with a wrong energy; it is worked out from their own protein, carbs and fat
        assertEquals(124.0, lib.food("pk-33")!!.per100.kcal, 0.5) // lentil, cooked
        assertEquals(59.0, lib.food("pk-93")!!.per100.kcal, 0.5) // jaman
        assertEquals(347.0, lib.food("pk-131")!!.per100.kcal, 0.5) // paneer (the book prints 35)
    }

    @Test
    fun numbersAreTheBooksOwn() {
        val chapati = lib.food("pk-19")!!
        assertEquals("Chapati (Roti), wheat bread", chapati.name)
        assertEquals(259.0, chapati.per100.kcal, 0.5)
        assertEquals(8.8, chapati.per100.protein, 0.05)
        assertEquals(57.0, chapati.per100.carbs, 0.05)
        assertEquals(163.0, lib.food("pk-9")!!.per100.kcal, 0.5) // rice, boiled
        assertEquals(66.0, lib.food("pk-134")!!.per100.kcal, 0.5) // cow milk
        assertEquals(874.0, lib.food("pk-173")!!.per100.kcal, 0.5) // ghee
        assertEquals("Food Composition Table for Pakistan (2001)", chapati.source)
        assertTrue(lib.food("pk-134")!!.liquid)
    }

    @Test
    fun everyRowAgreesWithItsOwnMacros() {
        for (f in pk) {
            val p = f.per100
            val atwater = 4 * p.protein + 4 * p.carbs + 9 * p.fat
            val gap = Math.abs(p.kcal - atwater)
            assertTrue("${f.id} ${f.name}: ${p.kcal} vs $atwater", gap <= 15 || gap / maxOf(p.kcal, atwater) <= 0.25)
            assertTrue("${f.id} kcal", p.kcal > 0 && p.kcal <= FoodSanity.MAX_KCAL_100)
        }
    }

    @Test
    fun foundByEnglishAndUrduNames() {
        assertTrue(lib.search("kela", null, 10).any { it.id == "pk-85" })
        assertTrue(lib.search("lassi", null, 10).any { it.id == "pk-129" })
        assertTrue(lib.search("chapati", null, 20).any { it.id == "pk-19" })
        assertTrue(lib.search("khajur", null, 10).any { it.id == "pk-87" })
    }

    @Test
    fun rawRowsAreKnownAsRaw() {
        assertTrue(FoodGrounding.isRawPk(lib.food("pk-26")!!)) // chickpea, raw
        assertTrue(FoodGrounding.isRawPk(lib.food("pk-62")!!)) // spinach
        assertFalse(FoodGrounding.isRawPk(lib.food("pk-27")!!)) // chickpea, cooked
        assertFalse(FoodGrounding.isRawPk(lib.food("pk-9")!!)) // rice, boiled
        assertFalse(FoodGrounding.isRawPk(lib.food("pk-19")!!)) // chapati
        assertFalse(FoodGrounding.isRawPk(lib.food("pk-167")!!)) // egg, boiled
    }

    @Test
    fun cookedFoodIsNeverTakenFromARawRow() {
        for (name in listOf("boiled chickpeas", "cooked spinach", "boiled potato", "cooked mung bean")) {
            val m = FoodGrounding.match(name, lib)
            assertFalse("$name -> ${m?.id}", m != null && FoodGrounding.isRawPk(m))
        }
        assertNotNull(FoodGrounding.match("chapati", lib))
    }

    @Test
    fun theVitaminAndMineralPagesAreThere() {
        // every Pakistani food has a row, and the book's own numbers are read as printed
        assertTrue(pk.count { lib.microOf(it.id).isNotEmpty() } > 180) // the rest print only zeros (a pure oil)
        val milk = lib.microOf("pk-134") // cow milk
        assertEquals(120.0, milk["calcium"]!!, 1e-6)
        assertEquals(87.0, milk["phosphorus"]!!, 1e-6)
        assertEquals(0.16, milk["vit-b2"]!!, 1e-6)
        assertEquals(44.0, milk["vit-a"]!!, 1e-6) // animal food: the printed vitamin A
        assertEquals(14.0, milk["cholesterol"]!!, 1e-6)
        assertEquals(1.1, milk["iodine"]!!, 1e-6) // printed 11 ppb: 0.1 microgram per ppb in 100 g
        // carrot: vitamin A comes from the carotene (8836 / 12), not from the printed column, which does not agree with it
        val carrot = lib.microOf("pk-66")
        assertEquals(8836.0, carrot["beta-carotene"]!!, 1e-6)
        assertEquals(8836.0 / 12, carrot["vit-a"]!!, 0.01)
        // the turmeric thiamin that repeats its iron is not read
        assertTrue("vit-b1" !in lib.microOf("pk-80"))
        // nothing for the foods left out
        assertNull(lib.food("pk-43"))
        assertTrue(lib.microOf("pk-43").isEmpty())
    }
}
