package com.openpos.app.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.openpos.app.data.SettingsPrefs
import com.openpos.app.ui.cart.CartViewModel

/**
 * Shows [content] only if the logged-in account is allowed to use
 * [permissionKey] (see com.openpos.app.data.Permission) — otherwise a
 * simple "needs admin permission" message, so a cashier without this
 * permission can't reach the screen at all rather than seeing a
 * half-disabled one.
 */
@Composable
fun RequiresPermission(
    cartViewModel: CartViewModel,
    permissionKey: String,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val requireStaffPin = SettingsPrefs.requireStaffPin(context)
    if (cartViewModel.hasPermission(requireStaffPin, permissionKey)) {
        content()
    } else {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Default.Lock, contentDescription = null)
                androidx.compose.foundation.layout.Spacer(Modifier.padding(4.dp))
                Text(
                    "This needs permission from an admin.",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    "Ask an admin to grant it from Settings > Manage staff.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
