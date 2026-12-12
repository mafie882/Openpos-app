package com.openpos.app.data

import android.content.Context

/** What this phone is in a business with more than one shop. */
enum class ShopMode(val label: String) {
    /** One shop, one phone: how the app always worked. Invoices start with "INV". */
    SINGLE("Single shop"),

    /** Receives the outlets' end-of-day files and shows every shop's figures. */
    MAIN("Main shop"),

    /** Sends its day to the main shop. */
    OUTLET("Outlet")
}

/**
 * Which shop this phone is: a mode, a short code and a name. The code starts
 * every invoice number (OUT1-000123-482), so bills from different shops never
 * clash, and it names the shop in the files it sends. Stored in
 * [SettingsPrefs], so it is part of a backup like every other setting.
 */
object ShopIdentity {
    private val CODE = Regex("^[A-Z0-9]{2,6}$")

    fun mode(context: Context): ShopMode =
        ShopMode.entries.firstOrNull { it.name == SettingsPrefs.shopMode(context) } ?: ShopMode.SINGLE

    fun code(context: Context): String = SettingsPrefs.shopCode(context)

    fun name(context: Context): String = SettingsPrefs.shopName(context)

    fun isValidCode(code: String): Boolean = CODE.matches(code)

    /** Upper-case letters and digits only, at most 6: what a typed code is cleaned to. */
    fun cleanCode(typed: String): String =
        typed.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(6)

    fun save(context: Context, mode: ShopMode, code: String, name: String) {
        SettingsPrefs.setShop(context, mode.name, if (mode == ShopMode.SINGLE) "" else code, name.trim())
    }

    /** "INV" for a single shop, otherwise this shop's code. */
    fun invoicePrefix(context: Context): String {
        val code = code(context)
        return if (mode(context) != ShopMode.SINGLE && isValidCode(code)) code else "INV"
    }

    /** What to call this shop on screen and in files: its name, else its code. */
    fun displayName(context: Context): String =
        name(context).ifBlank { code(context) }.ifBlank { "This shop" }
}
