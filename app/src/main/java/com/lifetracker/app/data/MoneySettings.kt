package com.lifetracker.app.data

import android.content.Context
import androidx.core.content.edit

/** Money settings kept on the phone: the currency symbol and the money you started with. */
class MoneySettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("money", Context.MODE_PRIVATE)

    var currency: String
        get() = prefs.getString("currency", DEFAULT_CURRENCY) ?: DEFAULT_CURRENCY
        set(value) = prefs.edit { putString("currency", value.trim().take(4).ifEmpty { DEFAULT_CURRENCY }) }

    /** Money you already had before you began logging. It is added to the total balance once. */
    var startingBalance: Double
        get() = prefs.getString("startingBalance", null)?.toDoubleOrNull() ?: 0.0
        set(value) = prefs.edit { putString("startingBalance", value.toString()) }

    companion object {
        const val DEFAULT_CURRENCY = "₹"
    }
}
