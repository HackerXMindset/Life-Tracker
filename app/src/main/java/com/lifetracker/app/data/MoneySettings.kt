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

    /** Which stretch of time the Money screen shows: its mode name, and the two dates for a custom range. */
    var rangeMode: String
        get() = prefs.getString("rangeMode", null) ?: "All"
        set(value) = prefs.edit { putString("rangeMode", value) }
    var rangeFrom: String
        get() = prefs.getString("rangeFrom", null) ?: ""
        set(value) = prefs.edit { putString("rangeFrom", value) }
    var rangeTo: String
        get() = prefs.getString("rangeTo", null) ?: ""
        set(value) = prefs.edit { putString("rangeTo", value) }

    /** How many columns of categories the Add screen shows: 4 or 5. */
    var categoryColumns: Int
        get() = if (prefs.getInt("categoryColumns", 4) == 5) 5 else 4
        set(value) = prefs.edit { putInt("categoryColumns", if (value == 5) 5 else 4) }

    /** Which money book is open ("" = the main book). */
    var currentLedger: String
        get() = prefs.getString("currentLedger", "") ?: ""
        set(value) = prefs.edit { putString("currentLedger", value) }

    /** What the main money book is called. */
    var mainLedgerName: String
        get() = prefs.getString("mainLedgerName", "Main") ?: "Main"
        set(value) = prefs.edit { putString("mainLedgerName", value.trim().take(24).ifEmpty { "Main" }) }

    /** Whether Home shows the budget strip (when a total budget is set). */
    var showBudgetOnHome: Boolean
        get() = prefs.getBoolean("showBudgetOnHome", true)
        set(value) = prefs.edit { putBoolean("showBudgetOnHome", value) }

    /** The day of the month a budget month starts on, 1 to 28. */
    var monthStartDay: Int
        get() = prefs.getInt("monthStartDay", 1).coerceIn(1, 28)
        set(value) = prefs.edit { putInt("monthStartDay", value.coerceIn(1, 28)) }

    /** What was searched for lately, newest first. */
    var recentSearches: List<String>
        get() = (prefs.getString("recentSearches", "") ?: "").split('\u001F').filter { it.isNotBlank() }
        set(value) = prefs.edit { putString("recentSearches", value.joinToString("\u001F")) }

    /** People you added by name before any entry names them (a person is otherwise only known from the entries). */
    var knownPeople: List<String>
        get() = (prefs.getString("knownPeople", "") ?: "").split('\u001F').filter { it.isNotBlank() }
        set(value) = prefs.edit { putString("knownPeople", value.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.joinToString("\u001F")) }

    /**
     * Calls [onChange] whenever any money setting changes, whoever changed it (the assistant, for one). Returns the call that stops listening.
     * The listener is held by the returned stopper's closure, so keep that for as long as you want to hear.
     */
    fun listen(onChange: () -> Unit): () -> Unit {
        val l = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> onChange() }
        prefs.registerOnSharedPreferenceChangeListener(l)
        return { prefs.unregisterOnSharedPreferenceChangeListener(l) }
    }

    companion object {
        const val DEFAULT_CURRENCY = "₹"
    }
}
