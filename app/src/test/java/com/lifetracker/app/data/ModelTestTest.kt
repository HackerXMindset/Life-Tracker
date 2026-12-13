package com.lifetracker.app.data

import com.lifetracker.app.ui.promote
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The "test models on my meals" rules, and what the assistant is told about food. */
class ModelTestTest {
    private fun meal(date: String, name: String, source: String, kcal100: Double = 200.0, grams: Double = 100.0, minute: Int = 600, protein100: Double = 10.0) =
        MealEntity("$date$name", date, minute, "lunch", name, grams, kcal100, 20.0, 5.0, protein100, source, "")

    private val m1 = CompareModel(AiProvider.GEMINI, "a")
    private val m2 = CompareModel(AiProvider.GEMINI, "b")

    @Test
    fun onlyCorrectedMealsReadFromWordsAreUsedNewestFirst() {
        val meals = listOf(
            meal("2026-12-01", "Dal", FoodSource.tag(FoodSource.TEXT, true)),
            meal("2026-12-03", "Rice", FoodSource.tag(FoodSource.DATABASE, true)),
            meal("2026-12-02", "Egg", FoodSource.tag(FoodSource.TEXT, false)),
            meal("2026-12-04", "Photo thing", FoodSource.tag(FoodSource.PHOTO, true)),
            meal("2026-12-05", "Bar", FoodSource.tag(FoodSource.BARCODE, true)),
            meal("2026-12-06", "dal", FoodSource.tag(FoodSource.TEXT, true)),
        )
        assertEquals(listOf("dal", "Rice"), ModelTest.cases(meals, 5, false).map { it.text })
        // untouched meals only after the corrected ones, when asked
        assertEquals(listOf("dal", "Rice", "Egg"), ModelTest.cases(meals, 5, true).map { it.text })
        assertEquals(1, ModelTest.cases(meals, 1, false).size)
        assertTrue(ModelTest.cases(emptyList(), 5, true).isEmpty())
    }

    @Test
    fun errorsAreAveragedOverTheAnsweredMeals() {
        val cases = listOf(ModelTest.Case("a", 200.0, 10.0), ModelTest.Case("b", 100.0, 20.0), ModelTest.Case("c", 300.0, 5.0))
        val s = ModelTest.score(m1, cases, listOf(220.0 to 12.0, null, 270.0 to 5.0), listOf(2000L, 4000L))
        assertEquals(3, s.asked)
        assertEquals(2, s.answered)
        assertEquals(10.0, s.kcalErrorPct!!, 0.001)
        assertEquals(1.0, s.protein(), 0.001)
        assertEquals(3.0, s.seconds!!, 0.001)
        val none = ModelTest.score(m2, cases, listOf(null, null, null), emptyList(), "busy")
        assertNull(none.kcalErrorPct)
        assertTrue(ModelTest.line(none).startsWith("No answer: busy"))
    }

    private fun ModelTest.Score.protein() = proteinErrorG!!

    @Test
    fun theWinnerHasTheLowestErrorAndAnsweredEnough() {
        val cases = List(5) { ModelTest.Case("x$it", 100.0, 5.0) }
        val exactButRare = ModelTest.score(m1, cases, listOf(100.0 to 5.0, null, null, null, null), listOf(1000L))
        val close = ModelTest.score(m2, cases, List(5) { 110.0 to 5.0 }, List(5) { 3000L })
        assertEquals(m2, ModelTest.winner(listOf(exactButRare, close))!!.entry)
        assertNull(ModelTest.winner(listOf(exactButRare)))
        val slowSame = ModelTest.score(m1, cases, List(5) { 110.0 to 5.0 }, List(5) { 9000L })
        assertEquals(m2, ModelTest.winner(listOf(slowSame, close))!!.entry)
    }

    @Test
    fun aWinnerGoesToTheFrontOfTheList() {
        assertEquals("c, a, b", promote("a, b, c", "c"))
        assertEquals("a", promote("", "a"))
        assertEquals("B, a", promote("a, b", "B"))
    }

    @Test
    fun theAssistantSeesTodayInFullAndTheWeekAsTotals() {
        val today = LocalDate.of(2026, 12, 12)
        val meals = listOf(
            meal("2026-12-12", "Oats", "t", kcal100 = 400.0, grams = 50.0, minute = 480, protein100 = 12.0),
            meal("2026-12-12", "Dal", "t", kcal100 = 100.0, grams = 200.0, minute = 780, protein100 = 8.0),
            meal("2026-12-10", "Rice", "t", kcal100 = 130.0, grams = 300.0),
            meal("2026-11-01", "Old", "t"),
        )
        val goal = FoodGoalEntity("2026-12-01", 2000.0, 250.0, 60.0, 100.0)
        val text = AgentLookups.foodSnapshot(meals, goal, today)
        assertTrue(text, "FOOD today: 400 kcal eaten, protein 22 g" in text)
        assertTrue(text, "left 1600 kcal, protein 78 g" in text)
        assertTrue(text, "2026-12-12 Sat: 400 / 22" in text)
        assertTrue(text, "2026-12-10 Thu: 390 / 30" in text)
        assertTrue(text, "2026-12-11 Fri: nothing logged" in text)
        assertTrue(text, "Oats 50 g 200 kcal, 6/10/3" in text)
        assertTrue("Old" !in text)
        assertNotNull(AgentLookups.foodSnapshot(emptyList(), null, today))
    }
}
