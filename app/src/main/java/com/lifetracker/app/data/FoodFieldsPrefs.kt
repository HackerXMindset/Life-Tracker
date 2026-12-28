package com.lifetracker.app.data

import android.content.Context
import androidx.core.content.edit

fun FoodFields.load(context: Context): List<String> =
    decode(context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString("ids", null))

fun FoodFields.save(context: Context, ids: List<String>) {
    context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit { putString("ids", encode(ids)) }
}

/** The boxes as they are now, for the form and for the photo reader. */
suspend fun FoodFields.defs(context: Context): List<FieldDef> =
    defsFor(load(context), AppDatabase.get(context).foodDao().allNutrients())
