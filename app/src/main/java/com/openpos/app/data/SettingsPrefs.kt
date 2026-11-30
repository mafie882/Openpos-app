package com.openpos.app.data

import android.content.Context

/**
 * A handful of local app preferences — plain SharedPreferences, never
 * synced anywhere. Staff PIN lock is off by default: most small shops
 * running this app are a single person and don't need it.
 */
object SettingsPrefs {
    private const val PREFS_NAME = "openpos_settings"
    private const val KEY_REQUIRE_STAFF_PIN = "require_staff_pin"
    private const val KEY_CURRENCY_SYMBOL = "currency_symbol"
    private const val KEY_BUSINESS_NAME = "business_name"
    private const val KEY_BUSINESS_ADDRESS = "business_address"
    private const val KEY_BUSINESS_PHONE = "business_phone"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun requireStaffPin(context: Context): Boolean =
        prefs(context).getBoolean(KEY_REQUIRE_STAFF_PIN, false)

    fun setRequireStaffPin(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_REQUIRE_STAFF_PIN, value).apply()
    }

    /** Persisted currency symbol, so it survives app restarts instead of resetting to "$" every time. */
    fun currencySymbol(context: Context): String =
        prefs(context).getString(KEY_CURRENCY_SYMBOL, "$") ?: "$"

    fun setCurrencySymbol(context: Context, value: String) {
        prefs(context).edit().putString(KEY_CURRENCY_SYMBOL, value.ifBlank { "$" }).apply()
    }

    fun businessName(context: Context): String =
        prefs(context).getString(KEY_BUSINESS_NAME, "") ?: ""

    fun setBusinessName(context: Context, value: String) {
        prefs(context).edit().putString(KEY_BUSINESS_NAME, value).apply()
    }

    fun businessAddress(context: Context): String =
        prefs(context).getString(KEY_BUSINESS_ADDRESS, "") ?: ""

    fun setBusinessAddress(context: Context, value: String) {
        prefs(context).edit().putString(KEY_BUSINESS_ADDRESS, value).apply()
    }

    fun businessPhone(context: Context): String =
        prefs(context).getString(KEY_BUSINESS_PHONE, "") ?: ""

    fun setBusinessPhone(context: Context, value: String) {
        prefs(context).edit().putString(KEY_BUSINESS_PHONE, value).apply()
    }
}
