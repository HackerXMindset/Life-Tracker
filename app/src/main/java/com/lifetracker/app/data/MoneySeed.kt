package com.lifetracker.app.data

import androidx.sqlite.db.SupportSQLiteDatabase

/* How the phone puts the starter categories into its database. The list itself is in MoneyTables.kt, shared with the PC. */

/** Fills an empty table. Never overwrites a row that is already there. */
fun DefaultMoneyCategories.seed(db: SupportSQLiteDatabase) {
    for (c in list) {
        db.execSQL(
            "INSERT OR IGNORE INTO `money_categories` (`id`, `name`, `color`, `kind`, `sortOrder`, `archived`, `icon`) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?)",
            arrayOf<Any?>(c.id, c.name, c.color, c.kind, c.sortOrder, if (c.archived) 1 else 0, c.icon),
        )
    }
}

/** Database 22: the starter categories get their icons. A category you already gave an icon keeps it. */
fun DefaultMoneyCategories.giveIcons(db: SupportSQLiteDatabase) {
    for (c in list) {
        db.execSQL("UPDATE `money_categories` SET `icon` = ? WHERE `id` = ? AND `icon` = ''", arrayOf<Any?>(c.icon, c.id))
    }
}
