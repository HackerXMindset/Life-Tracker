package com.lifetracker.app.data

import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.io.File
import kotlinx.coroutines.Dispatchers

object KairosDb {
    fun open(file: File): KairosDatabase {
        file.absoluteFile.parentFile?.mkdirs()
        return Room.databaseBuilder<KairosDatabase>(name = file.absolutePath)
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .addMigrations(FOOD_TABLES, FOOD_EXTRA_TABLES, MONEY_TABLES, ACTIVITY_TABLE)
            .build()
    }

    /** Version 5: the phone's activities, so the ones made there are known here. */
    private val ACTIVITY_TABLE = object : Migration(4, 5) {
        override fun migrate(connection: SQLiteConnection) {
            connection.execSQL(
                "CREATE TABLE IF NOT EXISTS `activity_types` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `color` INTEGER NOT NULL, " +
                    "`goalMinutes` INTEGER NOT NULL, `goalKind` INTEGER NOT NULL, `archived` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, " +
                    "`icon` TEXT NOT NULL, PRIMARY KEY(`id`))",
            )
        }
    }

    /** Version 4: the phone's money tables. */
    private val MONEY_TABLES = object : Migration(3, 4) {
        override fun migrate(connection: SQLiteConnection) {
            listOf(
                "CREATE TABLE IF NOT EXISTS `money_categories` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `color` INTEGER NOT NULL, `kind` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, `archived` INTEGER NOT NULL, `icon` TEXT NOT NULL, `parentId` TEXT NOT NULL, PRIMARY KEY(`id`))",
                "CREATE TABLE IF NOT EXISTS `money_items` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `kind` INTEGER NOT NULL, `categoryId` TEXT NOT NULL, `amount` REAL NOT NULL, `type` INTEGER NOT NULL, `chargeDay` INTEGER NOT NULL, `startDate` TEXT NOT NULL, `endDate` TEXT NOT NULL, `lastPosted` TEXT NOT NULL, `archived` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, `source` INTEGER NOT NULL, `paidBy` TEXT NOT NULL, PRIMARY KEY(`id`))",
                "CREATE TABLE IF NOT EXISTS `money_entries` (`id` TEXT NOT NULL, `date` TEXT NOT NULL, `kind` INTEGER NOT NULL, `categoryId` TEXT NOT NULL, `name` TEXT NOT NULL, `amount` REAL NOT NULL, `note` TEXT NOT NULL, `itemId` TEXT NOT NULL, `source` INTEGER NOT NULL, `paidBy` TEXT NOT NULL, `person` TEXT NOT NULL, `accountId` TEXT NOT NULL, `toAccountId` TEXT NOT NULL, `tags` TEXT NOT NULL, `excludeFromBudget` INTEGER NOT NULL, `ledgerId` TEXT NOT NULL, PRIMARY KEY(`id`))",
                "CREATE INDEX IF NOT EXISTS `index_money_entries_date` ON `money_entries` (`date`)",
                "CREATE TABLE IF NOT EXISTS `money_ledgers` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `currency` TEXT NOT NULL, `startBalance` REAL NOT NULL, `sortOrder` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                "CREATE TABLE IF NOT EXISTS `money_budgets` (`id` TEXT NOT NULL, `categoryId` TEXT NOT NULL, `amount` REAL NOT NULL, `createdAt` INTEGER NOT NULL, `ledgerId` TEXT NOT NULL, PRIMARY KEY(`id`))",
                "CREATE TABLE IF NOT EXISTS `money_accounts` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `type` TEXT NOT NULL, `color` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, `archived` INTEGER NOT NULL, `startBalance` REAL NOT NULL, PRIMARY KEY(`id`))",
                "CREATE TABLE IF NOT EXISTS `money_tags` (`name` TEXT NOT NULL, `color` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, PRIMARY KEY(`name`))",
            ).forEach { connection.execSQL(it) }
        }
    }

    /** Version 3: the phone's supplements, weigh-ins, fasts, meal prep, meal plans and food trackers. */
    private val FOOD_EXTRA_TABLES = object : Migration(2, 3) {
        override fun migrate(connection: SQLiteConnection) {
            listOf(
                "CREATE TABLE IF NOT EXISTS `supplements` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `dose` TEXT NOT NULL, `atMinute` INTEGER NOT NULL, `weekdays` INTEGER NOT NULL, `everyDays` INTEGER NOT NULL, `fromDate` TEXT NOT NULL, `untilDate` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, `archived` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                "CREATE TABLE IF NOT EXISTS `supplement_taken` (`supplementId` TEXT NOT NULL, `date` TEXT NOT NULL, `minuteOfDay` INTEGER NOT NULL, PRIMARY KEY(`supplementId`, `date`))",
                "CREATE TABLE IF NOT EXISTS `weights` (`date` TEXT NOT NULL, `kg` REAL NOT NULL, PRIMARY KEY(`date`))",
                "CREATE TABLE IF NOT EXISTS `fasts` (`id` TEXT NOT NULL, `startMs` INTEGER NOT NULL, `endMs` INTEGER NOT NULL, `goalHours` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                "CREATE TABLE IF NOT EXISTS `batches` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `items` TEXT NOT NULL, `createdMs` INTEGER NOT NULL, `cookedGrams` REAL NOT NULL, `leftGrams` REAL NOT NULL, `portions` INTEGER NOT NULL, `deletedMs` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                "CREATE TABLE IF NOT EXISTS `meal_plans` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `breakfast` TEXT NOT NULL, `lunch` TEXT NOT NULL, `dinner` TEXT NOT NULL, `snack` TEXT NOT NULL, `createdMs` INTEGER NOT NULL, `deletedMs` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                "CREATE TABLE IF NOT EXISTS `food_trackers` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `icon` TEXT NOT NULL, `color` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, `archived` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                "CREATE TABLE IF NOT EXISTS `tracker_events` (`id` TEXT NOT NULL, `trackerId` TEXT NOT NULL, `date` TEXT NOT NULL, `minuteOfDay` INTEGER NOT NULL, `note` TEXT NOT NULL, PRIMARY KEY(`id`))",
            ).forEach { connection.execSQL(it) }
        }
    }

    /** Version 2 adds food. Nothing that was already there is touched. Room checks the result against the tables when it opens. */
    private val FOOD_TABLES = object : Migration(1, 2) {
        override fun migrate(connection: SQLiteConnection) {
            val numbers = listOf("kcal100", "protein100", "carbs100", "fat100", "fiber100", "sugar100", "sodium100", "sat100", "mono100", "poly100", "animal100")
                .joinToString(", ") { "`$it` REAL NOT NULL" }
            listOf(
                "CREATE TABLE IF NOT EXISTS `meals` (`id` TEXT NOT NULL, `date` TEXT NOT NULL, `minuteOfDay` INTEGER NOT NULL, " +
                    "`mealType` TEXT NOT NULL, `name` TEXT NOT NULL, `grams` REAL NOT NULL, $numbers, `source` TEXT NOT NULL, " +
                    "`raw` TEXT NOT NULL, `foodId` TEXT NOT NULL, `amino` TEXT NOT NULL, `extra` TEXT NOT NULL, PRIMARY KEY(`id`))",
                "CREATE INDEX IF NOT EXISTS `index_meals_date` ON `meals` (`date`)",
                "CREATE TABLE IF NOT EXISTS `foods` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, $numbers, `amino` TEXT NOT NULL, " +
                    "`liquid` INTEGER NOT NULL, `portionKind` TEXT NOT NULL, `portionGrams` REAL NOT NULL, `category` TEXT NOT NULL, " +
                    "`cookedYield` REAL NOT NULL, `createdMs` INTEGER NOT NULL, `deletedMs` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                "CREATE TABLE IF NOT EXISTS `food_favourites` (`foodId` TEXT NOT NULL, `addedMs` INTEGER NOT NULL, PRIMARY KEY(`foodId`))",
                "CREATE TABLE IF NOT EXISTS `saved_meals` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `items` TEXT NOT NULL, " +
                    "`color` INTEGER NOT NULL, `createdMs` INTEGER NOT NULL, `deletedMs` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                "CREATE TABLE IF NOT EXISTS `food_goals` (`date` TEXT NOT NULL, `kcal` REAL NOT NULL, `carbs` REAL NOT NULL, " +
                    "`fat` REAL NOT NULL, `protein` REAL NOT NULL, PRIMARY KEY(`date`))",
                "CREATE TABLE IF NOT EXISTS `water_log` (`date` TEXT NOT NULL, `ml` INTEGER NOT NULL, PRIMARY KEY(`date`))",
                "CREATE TABLE IF NOT EXISTS `nutrients` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `unit` TEXT NOT NULL, `group` TEXT NOT NULL, " +
                    "`target` REAL NOT NULL, `hidden` INTEGER NOT NULL, `builtIn` INTEGER NOT NULL, `sortOrder` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                "CREATE TABLE IF NOT EXISTS `food_nutrients` (`foodRef` TEXT NOT NULL, `nutrientId` TEXT NOT NULL, `amount100` REAL NOT NULL, " +
                    "PRIMARY KEY(`foodRef`, `nutrientId`))",
            ).forEach { connection.execSQL(it) }
        }
    }
}
