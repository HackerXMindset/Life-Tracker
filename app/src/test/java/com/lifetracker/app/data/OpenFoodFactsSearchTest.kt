package com.lifetracker.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The answer of the Open Food Facts name search is read into a short list to choose from. */
class OpenFoodFactsSearchTest {
    private val body = """
        {"count": 6, "products": [
          {"code": "8901262010016", "product_name": "Salted Butter", "brands": "Amul, Other", "nutriments": {"energy-kcal_100g": 722}},
          {"code": "8901058000290", "product_name": "Maggi 2-minute Noodles", "brands": "Maggi", "nutriments": {"energy_100g": 1700}},
          {"code": "123", "product_name": "Too short a code", "nutriments": {"energy-kcal_100g": 100}},
          {"code": "8901234567890", "product_name": "No numbers", "nutriments": {}},
          {"code": "8901234567891", "product_name": "Impossible", "nutriments": {"energy-kcal_100g": 4000}},
          {"code": "8901262010016", "product_name": "Salted Butter again", "nutriments": {"energy-kcal_100g": 720}},
          {"code": "8901234567892", "product_name": "", "brands": "", "nutriments": {"energy-kcal_100g": 50}}
        ]}
    """.trimIndent()

    @Test
    fun onlyProductsWithABarcodeANameAndPossibleCaloriesAreListed() {
        val hits = OpenFoodFacts.parseSearch(body)
        assertEquals(listOf("8901262010016", "8901058000290"), hits.map { it.code })
        assertEquals("Amul Salted Butter", hits[0].name)
        assertEquals(722.0, hits[0].kcal, 1e-9)
        assertEquals(1700 / 4.184, hits[1].kcal, 1e-6) // only kilojoules given
    }

    @Test
    fun anAnswerThatIsNotAListGivesNothing() {
        assertTrue(OpenFoodFacts.parseSearch("not json").isEmpty())
        assertTrue(OpenFoodFacts.parseSearch("""{"products": null}""").isEmpty())
        assertTrue(OpenFoodFacts.parseSearch("{}").isEmpty())
    }
}
