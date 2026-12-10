package com.lifetracker.app.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Indian Nutrient Databank dishes that come with the app: every one is there, with its own numbers and a source. */
class FoodIndbTest {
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
    private val indb get() = lib.foods.filter { it.id.startsWith("indb-") }

    @Test
    fun allThousandAndFourteenDishesAreThere() {
        assertEquals(1014, indb.size)
        assertEquals(1014, indb.map { it.id }.toSet().size)
        assertTrue(indb.all { it.sourceTag == "INDB" && it.cuisine == "in" && !it.approx })
        assertTrue(indb.all { it.source == "Indian Nutrient Databank (INDB)" })
    }

    @Test
    fun numbersAreTheDatabanksOwn() {
        val tea = lib.food("indb-asc001")!!
        assertEquals("Hot tea (Garam Chai)", tea.name)
        assertEquals(16.0, tea.per100.kcal, 0.5)
        assertTrue(tea.liquid)
        assertEquals(PortionKind.Cup, tea.portion)
        // One serving weighs what the databank's own per-serving energy stands for: about 34 kcal for 211 g.
        assertEquals(211.0, tea.portionGrams, 1.0)
        assertEquals(FoodCat.Drink, tea.cat)
    }

    @Test
    fun wholeNumbersKeepTheirZeros() {
        // A 250 once became 25 when the file was written; these rows end in a zero in the databank.
        assertEquals(10.0, lib.food("indb-asc004")!!.per100.kcal, 0.5) // Iced tea
        assertEquals(250.0, lib.food("indb-asc042")!!.per100.kcal, 0.5) // Paneer pea sandwich (toasted)
        assertEquals(90.0, lib.food("indb-asc014")!!.per100.kcal, 0.5) // Hot cocoa
        assertEquals(60.0, lib.food("indb-asc037")!!.portionGrams, 0.5) // Egg and tomato sandwich: one sandwich
    }

    @Test
    fun caloriesAgreeWithTheMacrosExceptForTheDatabanksOwnOddities() {
        val off = indb.filter { f ->
            val atwater = 4 * f.per100.protein + 4 * f.per100.carbs + 9 * f.per100.fat
            Math.abs(f.per100.kcal - atwater) > maxOf(40.0, 0.3 * f.per100.kcal)
        }
        // The databank's own soups (ASC079 to ASC086 and a few more) do not add up; a tenfold slip would add hundreds.
        assertTrue("${off.size}: " + off.take(10).joinToString { it.id }, off.size <= 40)
    }

    @Test
    fun noDishHasImpossibleNumbers() {
        for (f in indb) {
            assertTrue("${f.id} kcal ${f.per100.kcal}", f.per100.kcal > 0 && f.per100.kcal <= FoodSanity.MAX_KCAL_100)
            assertTrue("${f.id} macros", f.per100.protein + f.per100.carbs + f.per100.fat <= 105)
            if (f.portion != null) assertTrue("${f.id} serving ${f.portionGrams}", f.portionGrams in 1.0..1200.0)
        }
    }

    @Test
    fun theyAreFoundByTheirEnglishAndLocalNames() {
        assertTrue(lib.search("garam chai").any { it.id == "indb-asc001" })
        assertTrue(lib.search("khichdi").any { it.id.startsWith("indb-") })
        assertTrue(lib.search("biryani").any { it.id.startsWith("indb-") })
    }

    @Test
    fun aFoodThatIsOnlyAnEstimateComesAfterAMeasuredOneWithTheSameKindOfMatch() {
        val head = "id\ten\tk\tp\tc\tf\tfi\tsu\tna\tml\tkind\tg\tan\tsa\tmu\tpo\taa\tcat\tax\tcy\tsrc\tcu\n"
        val small = FoodLibrary.parse(
            head + "guess\tLaddu\t400\t5\t60\t15\t\t\t\t\t\t\t\t\t\t\t\tsweet\t1\t\t\t\n" +
                "measured\tLaddu\t380\t6\t58\t14\t\t\t\t\t\t\t\t\t\t\t\tsweet\t\t\tINDB\tin\n",
            "id\ten\titems\n",
        )
        assertEquals(listOf("measured", "guess"), small.search("laddu").map { it.id })
    }

    @Test
    fun vitaminsAndMineralsComeAlong() {
        val m = lib.microOf("indb-asc001")
        assertTrue(m["calcium"]!! > 0)
        assertFalse(m.containsKey("vit-b12"))
        assertNotNull(lib.byRef("a:indb-asc001"))
    }

    @Test
    fun sourceIsNamedFromTheIdForAMealLoggedEarlier() {
        assertEquals("Indian Nutrient Databank (INDB)", FoodSource.label("app", "a:indb-asc001"))
        assertEquals("IFCT 2017 (National Institute of Nutrition)", FoodSource.label("app", "a:ifct-A001"))
        assertEquals("Built-in food table", FoodSource.label("app", "a:banana"))
    }
}
