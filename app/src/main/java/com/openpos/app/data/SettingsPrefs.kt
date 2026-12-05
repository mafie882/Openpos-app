package com.openpos.app.data

import android.content.Context
import com.openpos.app.ui.theme.AccentPreset
import com.openpos.app.ui.theme.ThemeMode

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
    private const val KEY_BANK_NAMES = "bank_names"
    private const val KEY_PAPER_WIDTH_MM = "paper_width_mm"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_ACCENT_PRESET = "accent_preset"

    private val defaultBankNames = listOf(
        "Dutch-Bangla Bank", "BRAC Bank", "Islami Bank", "Sonali Bank", "City Bank"
    )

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

    private const val SEP = "\u0001"

    /** The editable list of bank names shown as quick-pick chips at checkout. */
    fun bankNames(context: Context): List<String> {
        val raw = prefs(context).getString(KEY_BANK_NAMES, null)
        return if (raw == null) {
            defaultBankNames
        } else {
            raw.split(SEP).filter { it.isNotBlank() }
        }
    }

    fun setBankNames(context: Context, names: List<String>) {
        val cleaned = names.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        prefs(context).edit().putString(KEY_BANK_NAMES, cleaned.joinToString(SEP)).apply()
    }

    /** Thermal printer paper width in mm — 58 (narrow, most common) or 80 (wide). Affects how many characters fit per line. */
    fun paperWidthMm(context: Context): Int =
        prefs(context).getInt(KEY_PAPER_WIDTH_MM, 58)

    fun setPaperWidthMm(context: Context, mm: Int) {
        prefs(context).edit().putInt(KEY_PAPER_WIDTH_MM, mm).apply()
    }

    fun themeMode(context: Context): ThemeMode =
        runCatching { ThemeMode.valueOf(prefs(context).getString(KEY_THEME_MODE, null) ?: "") }
            .getOrDefault(ThemeMode.SYSTEM)

    fun setThemeMode(context: Context, mode: ThemeMode) {
        prefs(context).edit().putString(KEY_THEME_MODE, mode.name).apply()
    }

    fun accentPreset(context: Context): AccentPreset =
        runCatching { AccentPreset.valueOf(prefs(context).getString(KEY_ACCENT_PRESET, null) ?: "") }
            .getOrDefault(AccentPreset.BLUE)

    fun setAccentPreset(context: Context, preset: AccentPreset) {
        prefs(context).edit().putString(KEY_ACCENT_PRESET, preset.name).apply()
    }
}
