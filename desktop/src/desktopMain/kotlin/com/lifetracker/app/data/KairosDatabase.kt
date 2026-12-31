package com.lifetracker.app.data

import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * What the person writes on the PC (`kairos.db`), in the phone's own tables. The automatic record of programs and sites is kept
 * apart, in `activity.db`. A change to any table here needs a higher version and a migration: this file holds the person's own words.
 *
 * It sits with the desktop code, not the common code, because some of the phone's tables use food rules that live there.
 */
@Database(
    entities = [
        EntryEntity::class,
        HabitEntity::class,
        CompletionEntity::class,
        CategoryEntity::class,
        TodoTagEntity::class,
        TodoEntity::class,
        NoteEntity::class,
        ImportedItemEntity::class,
        MealEntity::class,
        FoodEntity::class,
        FoodFavouriteEntity::class,
        SavedMealEntity::class,
        FoodGoalEntity::class,
        WaterEntity::class,
        NutrientEntity::class,
        FoodNutrientEntity::class, SupplementEntity::class, SupplementTakenEntity::class, WeightEntity::class, FastEntity::class,
        BatchEntity::class, MealPlanEntity::class, FoodTrackerEntity::class, TrackerEventEntity::class,
        MoneyCategoryEntity::class, MoneyItemEntity::class, MoneyEntryEntity::class, MoneyLedgerEntity::class, MoneyBudgetEntity::class,
        MoneyAccountEntity::class, MoneyTagEntity::class,
        ActivityTypeEntity::class,
    ],
    version = 5,
    exportSchema = false,
)
abstract class KairosDatabase : RoomDatabase() {
    abstract fun entryDao(): EntryDao
    abstract fun habitDao(): HabitDao
    abstract fun planDao(): PlanDao
    abstract fun importDao(): ImportDao
    abstract fun foodDao(): FoodDao

    abstract fun foodExtrasDao(): FoodExtrasDao

    abstract fun moneyDao(): MoneyDao

    abstract fun activityDao(): ActivityTypeDao
}
