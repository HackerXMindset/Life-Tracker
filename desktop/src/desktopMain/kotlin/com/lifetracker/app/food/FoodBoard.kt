package com.lifetracker.app.food

import com.lifetracker.app.data.FoodDao
import com.lifetracker.app.data.FoodEntity
import com.lifetracker.app.data.FoodFavouriteEntity
import com.lifetracker.app.data.FoodGoalEntity
import com.lifetracker.app.data.FoodLibraryData
import com.lifetracker.app.data.FoodLogic
import com.lifetracker.app.data.FoodStats
import com.lifetracker.app.data.Loggable
import com.lifetracker.app.data.Macros
import com.lifetracker.app.data.MealEntity
import com.lifetracker.app.data.ReadyDish
import com.lifetracker.app.data.WaterEntity
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** One day of food. */
data class FoodDay(val date: LocalDate, val meals: List<MealEntity>, val eaten: Macros, val goal: FoodGoalEntity?, val waterMl: Int)

/** What the search box offers before anything is typed, and what search needs to know. */
data class FoodShelf(val own: List<FoodEntity>, val recent: List<MealEntity>, val starred: Set<String>)

/** The food log of the PC: the phone's tables and the phone's own rules (the mirrored `Food*.kt` files). */
class FoodBoard(private val dao: FoodDao, private val now: () -> LocalDateTime = LocalDateTime::now) {
    fun today(): LocalDate = now().toLocalDate()

    /** The meal that fits the time now. */
    fun mealTypeNow(): String = FoodLogic.mealTypeFor(minute())

    private fun minute(): Int = now().let { it.hour * 60 + it.minute }

    fun watchDay(date: LocalDate): Flow<FoodDay> =
        combine(dao.mealsOn(date.toString()), dao.waterOn(date.toString()), dao.observeGoals()) { meals, water, goals ->
            FoodDay(date, meals, FoodStats.totals(meals), FoodStats.goalFor(goals, date), water?.ml ?: 0)
        }

    fun watchShelf(): Flow<FoodShelf> =
        combine(dao.observeFoods(), dao.observeRecentMeals(), dao.observeFavourites()) { own, recent, favourites ->
            FoodShelf(own, recent, favourites.map { it.foodId }.toSet())
        }

    /** Your own foods first, then the built-in list; starred and recently eaten ones lead within their kind of match. */
    fun search(library: FoodLibraryData, shelf: FoodShelf, query: String, limit: Int = 30): List<Loggable> {
        if (query.isBlank()) return emptyList()
        val own = FoodLogic.searchOwn(shelf.own, query, limit).map { FoodLogic.of(it, emptyMap()) }
        val boost = shelf.starred + shelf.recent.map { it.foodId }.filter { it.isNotEmpty() }
        val listed = library.search(query, limit = limit, boost = boost).map { FoodLogic.of(it, library.microOf(it.id)) }
        return (own + listed).take(limit)
    }

    /** Logs [grams] of [food] and returns the meal, so it can be taken back. */
    suspend fun log(food: Loggable, grams: Double, mealType: String, date: LocalDate): MealEntity {
        val meal = FoodLogic.toMeal(food, grams, date.toString(), FoodLogic.minuteFor(mealType, date == today(), minute()), mealType)
        dao.upsertMeal(meal)
        return meal
    }

    /** A ready dish is logged as its parts, as on the phone. */
    suspend fun logDish(library: FoodLibraryData, dish: ReadyDish, mealType: String, date: LocalDate): List<MealEntity> =
        FoodLogic.dishParts(dish, library).map { (food, grams) -> log(food, grams, mealType, date) }

    suspend fun change(meal: MealEntity, grams: Double, mealType: String) = dao.upsertMeal(meal.copy(grams = grams, mealType = mealType))

    suspend fun delete(meal: MealEntity) = dao.deleteMeal(meal)

    suspend fun restore(meal: MealEntity) = dao.upsertMeal(meal)

    /**
     * Logs what you typed, for the whole amount ([grams] 0 means 100). With [keep] it also becomes one of your foods.
     * Returns the meal, or null when there is no name.
     */
    suspend fun quickAdd(
        name: String, grams: Double, kcal: Double, protein: Double, carbs: Double, fat: Double,
        mealType: String, date: LocalDate, keep: Boolean,
    ): MealEntity? {
        if (name.isBlank()) return null
        val amount = if (grams > 0) grams else 100.0
        val food = FoodLogic.foodFromQuickAdd(name, grams, kcal, protein, carbs, fat, nowMs = System.currentTimeMillis())
        if (keep) dao.upsertFood(food)
        val loggable = FoodLogic.of(food, emptyMap()).let { if (keep) it else it.copy(ref = "") }
        return log(loggable, amount, mealType, date)
    }

    suspend fun water(date: LocalDate, deltaMl: Int) {
        val key = date.toString()
        dao.setWater(WaterEntity(key, ((dao.water(key)?.ml ?: 0) + deltaMl).coerceAtLeast(0)))
    }

    /** The goals from [date] on. */
    suspend fun setGoal(date: LocalDate, kcal: Double, protein: Double, carbs: Double, fat: Double) =
        dao.upsertGoals(listOf(FoodGoalEntity(date.toString(), kcal, carbs, fat, protein)))

    suspend fun star(ref: String, on: Boolean) {
        if (ref.isEmpty()) return
        if (on) dao.addFavourite(FoodFavouriteEntity(ref, System.currentTimeMillis())) else dao.removeFavourite(ref)
    }

    /** Hides one of your own foods. Meals already logged keep their numbers. */
    suspend fun forget(foodId: String) {
        dao.deleteFood(foodId, System.currentTimeMillis())
        dao.removeFavourite(foodId)
    }
}
