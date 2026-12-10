package com.openpos.app.ui.staff

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.openpos.app.data.Permission
import com.openpos.app.data.entity.StaffUser
import com.openpos.app.data.isActiveAdmin
import com.openpos.app.data.lastAdminProblem
import com.openpos.app.data.permissionSet
import com.openpos.app.data.permissionsToString
import com.openpos.app.data.pinTakenBy
import com.openpos.app.ui.common.appViewModel

private val roles = listOf("CASHIER", "ADMIN")

/**
 * Manage local, on-device staff PIN accounts. Nothing here is a real
 * login — just a 4+ digit code this app checks against its own local
 * database, so you can tell who rang up a sale.
 *
 * While the PIN lock is on, the last active admin can't be deleted,
 * switched off or made a cashier: nobody could open Settings again.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StaffListScreen(
    requireStaffPin: Boolean,
    loggedInStaffId: Long?,
    onBack: () -> Unit
) {
    val vm = appViewModel { app -> StaffViewModel(app.repository) }
    val staff by vm.staff.collectAsState()
    var editing by remember { mutableStateOf<StaffUser?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<StaffUser?>(null) }

    if (showEditor) {
        StaffEditDialog(
            initial = editing,
            allStaff = staff,
            requireStaffPin = requireStaffPin,
            onDismiss = { showEditor = false },
            onSave = {
                vm.saveStaff(it) { showEditor = false }
            }
        )
    }

    deleting?.let { target ->
        val problem = lastAdminProblem(requireStaffPin, staff, target, null)
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(if (problem == null) "Delete ${target.name}?" else "Can't delete ${target.name}") },
            text = {
                Text(
                    problem ?: buildString {
                        append("Their PIN will stop working. Sales they rang up keep their name.")
                        if (requireStaffPin && target.id == loggedInStaffId) {
                            append(" You're logged in as ${target.name}, so you'll be logged out.")
                        }
                    }
                )
            },
            confirmButton = {
                if (problem == null) {
                    TextButton(onClick = { vm.deleteStaff(target); deleting = null }) { Text("Delete") }
                } else {
                    TextButton(onClick = { deleting = null }) { Text("OK") }
                }
            },
            dismissButton = {
                if (problem == null) {
                    TextButton(onClick = { deleting = null }) { Text("Cancel") }
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Staff") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { editing = null; showEditor = true }) {
                Icon(Icons.Default.Add, contentDescription = "Add staff")
            }
        }
    ) { padding ->
        if (staff.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding).padding(24.dp), contentAlignment = Alignment.Center) {
                Text("No staff accounts yet. Tap + to add one — start with an admin account for yourself.")
            }
        } else {
            LazyColumn(Modifier.padding(padding)) {
                items(staff, key = { it.id }) { s ->
                    ListItem(
                        headlineContent = { Text(if (s.id == loggedInStaffId) "${s.name} (you)" else s.name) },
                        supportingContent = { Text(staffSummary(s)) },
                        trailingContent = {
                            Row {
                                IconButton(onClick = { editing = s; showEditor = true }) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit")
                                }
                                IconButton(onClick = { deleting = s }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete")
                                }
                            }
                        }
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

private fun staffSummary(s: StaffUser): String {
    val role = if (s.role == "ADMIN") "Admin · full access" else {
        val count = s.permissionSet().count { key -> Permission.all.any { it.first == key } }
        when (count) {
            0 -> "Cashier · selling only"
            1 -> "Cashier · 1 extra permission"
            else -> "Cashier · $count extra permissions"
        }
    }
    return if (s.isActive) role else "$role · switched off"
}

@Composable
private fun StaffEditDialog(
    initial: StaffUser?,
    allStaff: List<StaffUser>,
    requireStaffPin: Boolean,
    onDismiss: () -> Unit,
    onSave: (StaffUser) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var pin by remember { mutableStateOf(initial?.pin ?: "") }
    // The first account is usually the owner's, so suggest admin while there's no active admin.
    var role by remember { mutableStateOf(initial?.role ?: if (allStaff.none { it.isActiveAdmin() }) "ADMIN" else "CASHIER") }
    var isActive by remember { mutableStateOf(initial?.isActive ?: true) }
    var permissions by remember { mutableStateOf(initial?.permissionSet() ?: emptySet()) }

    val edited = (initial ?: StaffUser(name = "", pin = "")).copy(
        name = name.trim(),
        pin = pin,
        role = role,
        isActive = isActive,
        permissions = permissionsToString(permissions)
    )
    val pinOwner = if (pin.length >= 4) pinTakenBy(allStaff, pin, initial?.id ?: 0L) else null
    val problem = when {
        pinOwner != null -> "$pinOwner already uses this PIN. Each account needs its own PIN, so a PIN always means one person."
        initial != null -> lastAdminProblem(requireStaffPin, allStaff, initial, edited)
        else -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New staff account" else "Edit staff account") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it }, label = { Text("Name*") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    pin, { pin = it.filter { c -> c.isDigit() }.take(8) },
                    label = { Text("PIN (4+ digits)*") },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    roles.forEach { r ->
                        FilterChip(
                            selected = role == r,
                            onClick = { role = r },
                            label = { Text(if (r == "ADMIN") "Admin" else "Cashier") }
                        )
                    }
                }
                if (initial != null) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = isActive, onCheckedChange = { isActive = it })
                        Spacer(Modifier.width(8.dp))
                        Text("Active (can log in)")
                    }
                }
                if (role == "ADMIN") {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "An admin can do everything, including Settings, staff accounts and backups.",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    Spacer(Modifier.height(16.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(8.dp))
                    Text("Special permissions", style = MaterialTheme.typography.labelLarge)
                    Text(
                        "Off by default. Without any, a cashier can sell (cart, checkout, " +
                            "held orders, quotations), pick or add customers, look up past " +
                            "bills and see stock levels.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(4.dp))
                    Permission.all.forEach { (key, label) ->
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = key in permissions,
                                onCheckedChange = { checked ->
                                    permissions = if (checked) permissions + key else permissions - key
                                }
                            )
                        }
                    }
                }
                problem?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && pin.length >= 4 && problem == null,
                onClick = { onSave(edited) }
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
