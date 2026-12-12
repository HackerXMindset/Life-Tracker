package com.lifetracker.app.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The vitamin and mineral table shipped with the app (USDA SR Legacy, per 100 g). */
class FoodMicroAssetTest {
    private val assets = File("src/main/assets/food")
    private val lib = FoodLibrary.parse(
        FoodLibrary.join(File(assets, "foods.tsv").readText(), File(assets, "foods-india.tsv").readText(), File(assets, "foods-ifct.tsv").readText(), File(assets, "foods-indb.tsv").readText(), File(assets, "foods-usda.tsv").readText()),
        File(assets, "dishes.tsv").readText(),
        FoodLibrary.join(File(assets, "micro.tsv").readText(), File(assets, "micro-indb.tsv").readText(), File(assets, "micro-usda.tsv").readText()),
    )
    private val known = DefaultNutrients.list.map { it.id }.toSet()

    @Test
    fun everyRowIsAFoodInTheLibrary() {
        val ids = lib.foods.map { it.id }.toSet()
        assertTrue(lib.micro.size > 300)
        assertTrue(lib.micro.keys.all { it in ids })
    }

    @Test
    fun everyColumnIsANutrientTheAppKnows() {
        assertTrue(lib.micro.values.all { row -> row.keys.all { it in known } })
    }

    @Test
    fun valuesAreSane() {
        for ((id, row) in lib.micro) for ((n, v) in row) {
            // 100 g of food cannot hold more than 100 g of anything.
            val most = when (DefaultNutrients.list.first { it.id == n }.unit) { "g" -> 100.0; "mg" -> 100_000.0; else -> 100_000_000.0 }
            assertTrue("$id $n=$v", v > 0 && v < most)
        }
        // Per 100 g, values taken from the USDA table.
        assertEquals(8.7, lib.microOf("banana")["vit-c"]!!, 1e-9)
        assertEquals(5.0, lib.microOf("banana")["calcium"]!!, 1e-9)
    }

    @Test
    fun ifctFoodsHaveTheirVitaminsAndMinerals() {
        val atta = lib.microOf("ifct-A019")
        assertTrue(atta.isNotEmpty())
        assertEquals(30.94, atta["calcium"]!!, 1e-9)
        assertTrue(lib.micro.keys.count { it.startsWith("ifct-") } > 400)
    }

    @Test
    fun cookedDishesGetWorkedOutVitaminsWithoutTheHeatSensitiveOnes() {
        val dal = lib.microOf("dal-tadka")
        assertTrue(dal["iron"]!! > 0)
        assertTrue("vit-c" !in dal && "vit-b9" !in dal)
        assertTrue(lib.foods.first { it.id == "dal-tadka" }.per100.fiber > 0)
        // Plant foods carry no vitamin D from the tables (their D2 figures are not trusted); a mushroom does.
        assertTrue("vit-d" !in lib.microOf("ifct-A019"))
        assertTrue(lib.microOf("ifct-J001")["vit-d"]!! > 0)
    }

    @Test
    fun everyFileHasEveryNutrientColumnInTheSameOrder() {
        val heads = listOf("micro.tsv", "micro-indb.tsv", "micro-usda.tsv", "micro-pk.tsv").map { File(assets, it).readLines().first().split('\t') }
        assertEquals(heads[0], heads[1])
        assertEquals(heads[0], heads[2])
        assertEquals(heads[0], heads[3])
        assertEquals(77, heads[0].size) // id and 76 nutrients (iodine is the last: only the Pakistan table gives it)
        assertEquals(DefaultNutrients.list.map { it.id }.toSet(), heads[0].drop(1).toSet())
    }

    @Test
    fun ifctGivesEverythingItHasAndNotTheImpossible() {
        // A whole hen's egg: retinol, K2 and cholesterol are in the table; the table has no B12 or choline.
        val egg = lib.microOf("ifct-M001")
        assertEquals(198.0, egg["retinol"]!!, 1e-6)
        assertEquals(14.61, egg["vit-k2"]!!, 1e-6)
        assertEquals(366.0, egg["cholesterol"]!!, 1e-6)
        assertEquals(14.61, egg["vit-k"]!!, 1e-6) // K1 + K2, and the table has only K2 here
        assertTrue("vit-b12" !in egg)
        // IFCT's fish B6 (100 mg and more) and biotin (over 500 µg) are not possible and are left out.
        assertTrue("vit-b6" !in lib.microOf("ifct-P034"))
        assertTrue("vit-b7" !in lib.microOf("ifct-P034"))
        assertTrue(lib.microOf("ifct-A001")["chromium"]!! > 0)
    }

    @Test
    fun usdaAndTheIndianDatabankGiveTheirOtherNutrientsToo() {
        val usdaMilk = lib.foods.first { it.id.startsWith("sr-") && it.name.startsWith("Milk, whole") }
        assertTrue(lib.microOf(usdaMilk.id)["cholesterol"]!! > 0)
        assertTrue(lib.micro.keys.filter { it.startsWith("sr-") }.count { "epa" in lib.microOf(it) } > 1000)
        assertTrue(lib.micro.keys.count { it.startsWith("indb-") && "chromium" in lib.microOf(it) } > 900)
        assertTrue(lib.micro.keys.count { it.startsWith("indb-") && "carotenoids" in lib.microOf(it) } > 1000)
    }

    @Test
    fun theAmountsOfAFoodReadLikeAnyMap() {
        val m = lib.microOf("ifct-M001")
        assertEquals(m.size, m.entries.size)
        assertEquals(m.keys.toSet(), m.entries.map { it.key }.toSet())
        assertTrue(m.containsKey("calcium") && !m.containsKey("not-a-nutrient"))
        assertEquals(m.getValue("calcium"), m.entries.first { it.key == "calcium" }.value, 0.0)
        assertEquals(m, m.toMap())
    }
}
