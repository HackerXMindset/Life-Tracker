package com.lifetracker.app.data

import androidx.sqlite.db.SupportSQLiteDatabase

/** Fills the table with the built-in nutrients. A row that is already there (one you changed or switched on) is left alone. */
fun DefaultNutrients.seed(db: SupportSQLiteDatabase) {
    for (n in list) {
        db.execSQL(
            "INSERT OR IGNORE INTO `nutrients` (`id`, `name`, `unit`, `group`, `target`, `hidden`, `builtIn`, `sortOrder`) " +
                "VALUES (?, ?, ?, ?, ?, ?, 1, ?)",
            arrayOf<Any?>(n.id, n.name, n.unit, n.group, n.target, if (n.hidden) 1 else 0, n.sortOrder),
        )
    }
}
