package com.lifetracker.app.data

import android.content.Context
import androidx.core.content.edit

/** Money settings kept on the phone: the currency symbol and whether leftover money carries over. */
class MoneySettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("money", Context.MODE_PRIVATE)

    var currency: String
        get() = prefs.getString("currency", DEFAULT_CURRENCY) ?: DEFAULT_CURRENCY
        set(value) = prefs.edit { putString("currency", value.trim().take(4).ifEmpty { DEFAULT_CURRENCY }) }

    /** Whether what is left at the end of a period carries on into the next, until it is spent. On unless you switch it off. */
    var carryOver: Boolean
        get() = prefs.getBoolean("carryOver", true)
        set(value) = prefs.edit { putBoolean("carryOver", value) }

    companion object {
        const val DEFAULT_CURRENCY = "₹"
    }
}
