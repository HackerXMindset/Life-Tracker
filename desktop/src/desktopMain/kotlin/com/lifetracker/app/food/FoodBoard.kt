package com.lifetracker.app.food

import com.lifetracker.app.data.BatchEntity
import com.lifetracker.app.data.BatchMath
import com.lifetracker.app.data.DefaultNutrients
import com.lifetracker.app.data.FastEntity
import com.lifetracker.app.data.FoodDao
import com.lifetracker.app.data.FoodEntity
import com.lifetracker.app.data.FoodExtrasDao
import com.lifetracker.app.data.FoodFavouriteEntity
import com.lifetracker.app.data.FoodGoalEntity
import com.lifetracker.app.data.FoodLibraryData
import com.lifetracker.app.data.FoodLogic
import com.lifetracker.app.data.FoodSource
import com.lifetracker.app.data.FoodStats
import com.lifetracker.app.data.Loggable
import com.lifetracker.app.data.Macros
import com.lifetracker.app.data.MealEntity
import com.lifetracker.app.data.MealPlanEntity
import com.lifetracker.app.data.NutrientEntity
import com.lifetracker.app.data.PackagedFood
import com.lifetracker.app.data.Per100
import com.lifetracker.app.data.PhotoFood
import com.lifetracker.app.data.PlanMath
import com.lifetracker.app.data.PortionKind
import com.lifetracker.app.data.ReadyDish
import com.lifetracker.app.data.SavedMealEntity
import com.lifetracker.app.data.SavedMealItem
import com.lifetracker.app.data.SavedMealItems
import com.lifetracker.app.data.SupplementEntity
import com.lifetracker.app.data.SupplementTakenEntity
import com.lifetracker.app.data.WaterEntity
import com.lifetracker.app.data.WeightEntity
import com.lifetracker.app.data.atGrams
import com.lifetracker.app.data.toMeal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** One day of food. */
data class FoodDay(val date: LocalDate, val meals: List<MealEntity>, val eaten: Macros, val goal: FoodGoalEntity?, val waterMl: Int)

/** What the search box offers before anything is typed, and what search needs to know. */
data class FoodShelf(val own: List<FoodEntity>, val recent: List<MealEntity>, val starred: Set<String>)

/** The food log of the PC: the phone's tables and the phone's own rules (the mirrored `Food*.kt` files). */
class FoodBoard(
    private val dao: FoodDao,
    private val extras: FoodExtrasDao,
    private val now: () -> LocalDateTime = LocalDateTime::now,
) {
    fun today(): LocalDate = now().toLocalDate()

    fun nowMs(): Long = now().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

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

    // ---- saved meals ----

    fun watchSaved(): Flow<List<SavedMealEntity>> = dao.observeSavedMeals()

    /** Keeps [meals] as a saved meal you can add again. Null when there is no name or nothing to keep. */
    suspend fun saveAs(name: String, meals: List<MealEntity>): SavedMealEntity? {
        if (name.isBlank() || meals.isEmpty()) return null
        val saved = SavedMealEntity(
            id = FoodLogic.newSavedMealId(), name = name.trim(),
            items = SavedMealItems.encode(meals.map { SavedMealItem.of(it) }), createdMs = System.currentTimeMillis(),
        )
        dao.upsertSavedMeal(saved)
        return saved
    }

    /** Adds every food of a saved meal to the day. */
    suspend fun logSaved(saved: SavedMealEntity, mealType: String, date: LocalDate): List<MealEntity> {
        val minute = FoodLogic.minuteFor(mealType, date == today(), minute())
        val meals = SavedMealItems.decode(saved.items).map { it.asMeal(FoodLogic.newMealId(), date.toString(), minute, mealType) }
        dao.upsertMeals(meals)
        return meals
    }

    suspend fun forgetSaved(id: String) = dao.deleteSavedMeal(id, System.currentTimeMillis())

    // ---- vitamins and minerals ----

    /** Puts in the phone's starting list of nutrients. One you have changed is left alone. */
    suspend fun seedNutrients() {
        val have = dao.allNutrients().map { it.id }.toSet()
        val missing = DefaultNutrients.list.filter { it.id !in have }
        if (missing.isNotEmpty()) dao.upsertNutrients(missing)
    }

    fun watchNutrients(): Flow<List<NutrientEntity>> = dao.observeNutrients()

    suspend fun changeNutrient(nutrient: NutrientEntity, hidden: Boolean = nutrient.hidden, target: Double = nutrient.target) =
        dao.upsertNutrient(nutrient.copy(hidden = hidden, target = target))

    // ---- body weight ----

    fun watchWeights(): Flow<List<WeightEntity>> = extras.observeWeights()

    suspend fun weigh(date: LocalDate, kg: Double) = extras.setWeight(WeightEntity(date.toString(), kg))

    suspend fun unweigh(date: String) = extras.deleteWeight(date)

    // ---- supplements ----

    fun watchSupplements(): Flow<List<SupplementEntity>> = extras.observeSupplements()

    fun watchTaken(date: LocalDate): Flow<List<SupplementTakenEntity>> = extras.observeTakenOn(date.toString())

    /** [weekdays] as in [SupplementRules]; 0 means every day. */
    suspend fun addSupplement(name: String, dose: String, weekdays: Int) {
        if (name.isBlank()) return
        val order = extras.allSupplements().maxOfOrNull { it.sortOrder }?.plus(1) ?: 0
        extras.upsertSupplement(SupplementEntity("s:" + UUID.randomUUID().toString().take(12), name.trim(), dose.trim(), weekdays = weekdays, sortOrder = order))
    }

    suspend fun take(supplement: SupplementEntity, date: LocalDate, on: Boolean) {
        if (on) extras.setTaken(SupplementTakenEntity(supplement.id, date.toString(), minute())) else extras.clearTaken(supplement.id, date.toString())
    }

    suspend fun removeSupplement(supplement: SupplementEntity) {
        extras.deleteTakenOf(supplement.id)
        extras.deleteSupplement(supplement.id)
    }

    // ---- fasting ----

    fun watchFasts(): Flow<List<FastEntity>> = extras.observeFasts()

    /** Keeps a fast that started at [startMs] and ends now. */
    suspend fun endFast(startMs: Long, goalHours: Int) {
        val end = nowMs()
        if (startMs in 1 until end) extras.upsertFast(FastEntity("f:" + UUID.randomUUID().toString().take(12), startMs, end, goalHours))
    }

    suspend fun removeFast(id: String) = extras.deleteFast(id)

    // ---- packaged food ----

    /** A packaged food as something to log. It is not in your list until you keep it. */
    fun packaged(food: PackagedFood): Loggable = Loggable(
        ref = "", name = food.name,
        per100 = Per100(
            kcal = food.kcal, protein = food.protein, carbs = food.carbs, fat = food.fat, fiber = food.fiber, sugar = food.sugar,
            sodiumMg = food.sodiumMg, sat = food.sat, mono = food.mono, poly = food.poly,
        ),
        micro = emptyMap(), liquid = food.drink, portion = food.servingGrams?.let { PortionKind.Serving },
        portionGrams = food.servingGrams ?: 0.0, cat = null, cookedYield = 0.0, photoAsset = null,
    )

    /** Logs a packaged food, marked as from a barcode. With [keep] it also becomes one of your foods. */
    suspend fun logPackaged(food: Loggable, grams: Double, mealType: String, date: LocalDate, keep: Boolean): MealEntity {
        var ref = food.ref
        if (keep) {
            val per = food.per100
            val own = FoodEntity(
                id = FoodLogic.newFoodId(), name = food.name, kcal100 = per.kcal, protein100 = per.protein, carbs100 = per.carbs,
                fat100 = per.fat, fiber100 = per.fiber, sugar100 = per.sugar, sodium100 = per.sodiumMg, sat100 = per.sat,
                mono100 = per.mono, poly100 = per.poly, liquid = food.liquid,
                portionKind = food.portion?.key.orEmpty(), portionGrams = food.portionGrams, createdMs = System.currentTimeMillis(),
            )
            dao.upsertFood(own)
            ref = own.id
        }
        val meal = log(food.copy(ref = ref), grams, mealType, date).copy(source = FoodSource.tag(FoodSource.BARCODE, false))
        dao.upsertMeal(meal)
        return meal
    }

    // ---- read by AI ----

    /** What the AI is told you usually eat. */
    suspend fun recentMeals(): List<MealEntity> = dao.recentMealsNow()

    /** Logs a meal the AI read, at [grams], marked with where its numbers came from ([kind], one of [FoodSource]). */
    suspend fun logRead(food: PhotoFood, name: String, grams: Double, mealType: String, date: LocalDate, kind: String): MealEntity {
        val meal = food.atGrams(grams)
            .toMeal(name, mealType, date.toString(), FoodLogic.minuteFor(mealType, date == today(), minute()))
            .copy(source = FoodSource.tag(kind, false))
        dao.upsertMeal(meal)
        return meal
    }

    // ---- meal prep ----

    fun watchBatches(): Flow<List<BatchEntity>> = extras.observeBatches()

    /**
     * Keeps a pot you cooked. A new one is full; changing the weight of one you have started keeps the share that is left.
     * Null when there is no name or nothing in it.
     */
    suspend fun saveBatch(before: BatchEntity?, name: String, items: List<SavedMealItem>, cookedGrams: Double, portions: Int): BatchEntity? {
        if (name.isBlank() || items.isEmpty()) return null
        val total = if (cookedGrams > 0) cookedGrams else BatchMath.rawGrams(items)
        val oldTotal = before?.let { BatchMath.totalGrams(it) } ?: 0.0
        val batch = BatchEntity(
            id = before?.id ?: BatchMath.newId(), name = name.trim(), items = SavedMealItems.encode(items),
            createdMs = before?.createdMs ?: System.currentTimeMillis(), cookedGrams = cookedGrams,
            leftGrams = if (before == null || oldTotal <= 0) total else before.leftGrams / oldTotal * total,
            portions = portions.coerceIn(2, 12),
        )
        extras.upsertBatch(batch)
        return batch
    }

    /** Logs [grams] from the pot (never more than is left, when something is) and takes them off it. */
    suspend fun eatFromBatch(batch: BatchEntity, grams: Double, mealType: String, date: LocalDate): MealEntity? {
        if (grams <= 0) return null
        val eaten = grams.coerceAtMost(batch.leftGrams.takeIf { it > 0 } ?: grams)
        val meal = log(BatchMath.asFood(batch), eaten, mealType, date)
        extras.upsertBatch(batch.copy(leftGrams = (batch.leftGrams - eaten).coerceAtLeast(0.0)))
        return meal
    }

    /** Takes back an [eatFromBatch]: [batch] is the pot as it was before. */
    suspend fun putBack(batch: BatchEntity, meal: MealEntity) {
        dao.deleteMeal(meal)
        extras.upsertBatch(batch)
    }

    suspend fun removeBatch(id: String) = extras.deleteBatch(id, System.currentTimeMillis())

    // ---- meal plans ----

    fun watchPlans(): Flow<List<MealPlanEntity>> = extras.observePlans()

    /** Keeps a day's meals as a plan. Null when there is no name or nothing was eaten. */
    suspend fun planFromDay(name: String, meals: List<MealEntity>): MealPlanEntity? {
        if (name.isBlank() || meals.isEmpty()) return null
        val plan = FoodLogic.MEAL_TYPES.fold(MealPlanEntity(PlanMath.newId(), name.trim(), createdMs = System.currentTimeMillis())) { plan, type ->
            plan.withItems(type, meals.filter { it.mealType == type }.map { SavedMealItem.of(it) })
        }
        extras.upsertPlan(plan)
        return plan
    }

    /** Adds the plan's foods to the meals of [date] that have nothing yet. */
    suspend fun logPlan(plan: MealPlanEntity, date: LocalDate): List<MealEntity> {
        val today = date == today()
        val add = PlanMath.mealsToAdd(
            plan, date.toString(), dao.mealsOnceOn(date.toString()), { FoodLogic.minuteFor(it, today, minute()) }, FoodLogic::newMealId,
        )
        if (add.isNotEmpty()) dao.upsertMeals(add)
        return add
    }

    suspend fun removePlan(id: String) = extras.deletePlan(id, System.currentTimeMillis())
}
