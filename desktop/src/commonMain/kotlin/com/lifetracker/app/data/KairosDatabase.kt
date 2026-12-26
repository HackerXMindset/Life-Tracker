package com.lifetracker.app.data

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.RoomDatabaseConstructor

/**
 * What the person writes on the PC (`kairos.db`), in the phone's own tables. The automatic record of programs and sites is kept
 * apart, in `activity.db`. A change to any table here needs a higher version and a migration: this file holds the person's own words.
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
    ],
    version = 3,
    exportSchema = false,
)
@ConstructedBy(KairosDatabaseConstructor::class)
abstract class KairosDatabase : RoomDatabase() {
    abstract fun entryDao(): EntryDao
    abstract fun habitDao(): HabitDao
    abstract fun planDao(): PlanDao
    abstract fun importDao(): ImportDao
    abstract fun foodDao(): FoodDao

    abstract fun foodExtrasDao(): FoodExtrasDao
}

// Room writes the real version of this for each target.
@Suppress("NO_ACTUAL_FOR_EXPECT", "EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")
expect object KairosDatabaseConstructor : RoomDatabaseConstructor<KairosDatabase> {
    override fun initialize(): KairosDatabase
}
