package com.lifetracker.app.data

import kotlin.math.abs

/**
 * "Test models on my meals": meals you corrected are read again from their names by each model, and the answers are compared with
 * the numbers you ended up with. The rules live here, apart from the phone, so they can be tested.
 */
object ModelTest {
    const val MAX_MEALS = 10
    const val DEFAULT_MEALS = 5

    /** One meal to read again: what to type to the reader, and the numbers the user ended up with. */
    data class Case(val text: String, val kcal: Double, val protein: Double)

    /** What one model did over all the cases. Errors are null when it answered none. */
    data class Score(
        val entry: CompareModel,
        val asked: Int,
        val answered: Int,
        /** Average of |answer − yours| ÷ yours, in percent. */
        val kcalErrorPct: Double?,
        /** Average of |answer − yours|, in grams. */
        val proteinErrorG: Double?,
        /** Average seconds for one answer. */
        val seconds: Double?,
        /** Why the first failure happened, or "". */
        val problem: String = "",
    )

    /**
     * The newest meals to test with, newest first. Only meals the app read from words (typed or by database) and that you changed
     * afterwards ([FoodSource.edited]) count as "corrected"; with [includeUntouched] the meals you left as read are added after them.
     * A meal repeated by name is used once.
     */
    fun cases(meals: List<MealEntity>, count: Int, includeUntouched: Boolean): List<Case> {
        val readable = meals
            .filter { FoodSource.kind(it.source).let { k -> k == FoodSource.TEXT || k == FoodSource.DATABASE } }
            .filter { it.name.isNotBlank() && it.kcal > 0 }
            .sortedWith(compareByDescending<MealEntity> { it.date }.thenByDescending { it.minuteOfDay })
        val corrected = readable.filter { FoodSource.edited(it.source) }
        val chosen = if (includeUntouched) corrected + readable.filterNot { FoodSource.edited(it.source) } else corrected
        return chosen.distinctBy { it.name.trim().lowercase() }.take(count.coerceIn(1, MAX_MEALS))
            .map { Case(it.name.trim(), it.kcal, it.protein) }
    }

    /** The score of one model from what it answered for each case (kcal and protein, or null when it failed), in order. */
    fun score(entry: CompareModel, cases: List<Case>, answers: List<Pair<Double, Double>?>, millis: List<Long>, problem: String = ""): Score {
        val pairs = cases.zip(answers).mapNotNull { (c, a) -> a?.let { c to it } }
        if (pairs.isEmpty()) return Score(entry, cases.size, 0, null, null, null, problem)
        val kcalErr = pairs.map { (c, a) -> abs(a.first - c.kcal) / maxOf(c.kcal, 1.0) * 100 }.average()
        val protErr = pairs.map { (c, a) -> abs(a.second - c.protein) }.average()
        return Score(entry, cases.size, pairs.size, kcalErr, protErr, millis.average() / 1000.0, problem)
    }

    /**
     * The model to try first: the lowest calorie error among those that answered at least 60% of the cases; a tie goes to the quicker one.
     * Null when none qualifies.
     */
    fun winner(scores: List<Score>): Score? =
        scores.filter { it.kcalErrorPct != null && it.answered * 10 >= it.asked * 6 }
            .minWithOrNull(compareBy<Score> { Math.round((it.kcalErrorPct ?: 0.0) * 10) }.thenBy { it.seconds ?: Double.MAX_VALUE })

    /** One line for a model's score, in plain words. */
    fun line(s: Score): String =
        if (s.kcalErrorPct == null) "No answer" + (if (s.problem.isNotBlank()) ": " + s.problem else "")
        else "Calories off by " + Math.round(s.kcalErrorPct) + "% on average, protein by " + Math.round(s.proteinErrorG ?: 0.0) + " g · " +
            s.answered + " of " + s.asked + " answered · " + "%.1f".format(s.seconds ?: 0.0) + " s each"
}
