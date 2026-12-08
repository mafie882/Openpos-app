package com.openpos.app.data

import com.openpos.app.data.entity.StaffUser

/**
 * Optional extra abilities a CASHIER account can be granted by an admin,
 * beyond the basic Sell screen. An ADMIN account always has every
 * permission regardless of this list — these only matter when
 * SettingsPrefs.requireStaffPin() is on and the logged-in account is a
 * CASHIER.
 */
object Permission {
    const val VIEW_REPORTS = "VIEW_REPORTS"
    const val GIVE_DISCOUNTS = "GIVE_DISCOUNTS"
    const val PROCESS_REFUNDS = "PROCESS_REFUNDS"
    const val MANAGE_CREDIT_DUE = "MANAGE_CREDIT_DUE"

    val all = listOf(
        VIEW_REPORTS to "View sales reports",
        GIVE_DISCOUNTS to "Give discounts at checkout",
        PROCESS_REFUNDS to "Process refunds",
        MANAGE_CREDIT_DUE to "Manage credit, due, payables & advance orders"
    )
}

private const val SEP = ","

fun StaffUser.permissionSet(): Set<String> =
    if (permissions.isBlank()) emptySet() else permissions.split(SEP).filter { it.isNotBlank() }.toSet()

fun permissionsToString(keys: Set<String>): String = keys.joinToString(SEP)

/** True for an ADMIN always, or for a CASHIER that's been granted [key]. */
fun StaffUser.hasPermission(key: String): Boolean =
    role == "ADMIN" || permissionSet().contains(key)
