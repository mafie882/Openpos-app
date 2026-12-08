package com.openpos.app.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.openpos.app.data.SettingsPrefs
import com.openpos.app.ui.cart.CartViewModel
import com.openpos.app.ui.common.LocalProductImage
import com.openpos.app.ui.common.appViewModel
import com.openpos.app.ui.common.openPosApp
import com.openpos.app.ui.staff.StaffViewModel
import com.openpos.app.ui.theme.AccentPreset
import com.openpos.app.ui.theme.ThemeMode
import com.openpos.app.ui.theme.ThemeState
import com.openpos.app.util.ImageStore
import com.openpos.app.util.Money
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    cartViewModel: CartViewModel,
    onOpenCustomers: () -> Unit = {},
    onOpenStaff: () -> Unit = {},
    onOpenCreditSales: () -> Unit = {},
    onLockNow: () -> Unit = {}
) {
    val app = openPosApp()
    val staffVm = appViewModel { a -> StaffViewModel(a.repository) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var currencySymbol by remember { mutableStateOf(Money.symbol) }
    var businessName by remember { mutableStateOf(SettingsPrefs.businessName(context)) }
    var businessAddress by remember { mutableStateOf(SettingsPrefs.businessAddress(context)) }
    var businessPhone by remember { mutableStateOf(SettingsPrefs.businessPhone(context)) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
    var requireStaffPin by remember { mutableStateOf(SettingsPrefs.requireStaffPin(context)) }
    var bankNames by remember { mutableStateOf(SettingsPrefs.bankNames(context)) }
    var paperWidthMm by remember { mutableStateOf(SettingsPrefs.paperWidthMm(context)) }
    var newBankText by remember { mutableStateOf("") }
    var businessLogoPath by remember { mutableStateOf(SettingsPrefs.businessLogoPath(context)) }
    var footerMessage by remember { mutableStateOf(SettingsPrefs.footerMessage(context)) }
    var showStaffNameOnBill by remember { mutableStateOf(SettingsPrefs.showStaffNameOnBill(context)) }
    var showAmountInWordsOnBill by remember { mutableStateOf(SettingsPrefs.showAmountInWordsOnBill(context)) }
    var showItemNotesOnBill by remember { mutableStateOf(SettingsPrefs.showItemNotesOnBill(context)) }
    var showCustomerNameOnBill by remember { mutableStateOf(SettingsPrefs.showCustomerNameOnBill(context)) }
    var showBusinessAddressOnBill by remember { mutableStateOf(SettingsPrefs.showBusinessAddressOnBill(context)) }
    var showBusinessPhoneOnBill by remember { mutableStateOf(SettingsPrefs.showBusinessPhoneOnBill(context)) }
    var billFontSize by remember { mutableStateOf(SettingsPrefs.billFontSize(context)) }
    var billFieldOrder by remember { mutableStateOf(SettingsPrefs.billFieldOrder(context)) }

    val logoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            val newPath = ImageStore.copyToInternal(context, uri, ImageStore.BUSINESS_LOGO_DIR)
            if (newPath != null) {
                ImageStore.delete(businessLogoPath)
                businessLogoPath = newPath
                SettingsPrefs.setBusinessLogoPath(context, newPath)
            }
        }
    }

    // Admin-only sensitive settings (business details, currency, staff
    // accounts, backup/restore). When staff PIN is off, there's only one
    // person using this app, so everything is open. When it's on, a
    // CASHIER needs an ADMIN's PIN to get in here — entered once per visit
    // to this screen, not stored anywhere.
    var adminUnlockedThisVisit by remember { mutableStateOf(false) }
    var showAdminPinDialog by remember { mutableStateOf(false) }
    var adminPinError by remember { mutableStateOf<String?>(null) }
    val isAdmin = !requireStaffPin || cartViewModel.loggedInStaffRole == "ADMIN" || adminUnlockedThisVisit

    if (showAdminPinDialog) {
        var pin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAdminPinDialog = false },
            title = { Text("Admin PIN required") },
            text = {
                Column {
                    Text("These settings are restricted to admins. Ask an admin to enter their PIN.")
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { pin = it.filter { c -> c.isDigit() }.take(8); adminPinError = null },
                        label = { Text("Admin PIN") },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth()
                    )
                    adminPinError?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val staff = staffVm.byPin(pin)
                        if (staff != null && staff.role == "ADMIN") {
                            adminUnlockedThisVisit = true
                            showAdminPinDialog = false
                        } else {
                            adminPinError = "Incorrect PIN, or that PIN isn't an admin account."
                        }
                    }
                }) { Text("Unlock") }
            },
            dismissButton = {
                TextButton(onClick = { showAdminPinDialog = false }) { Text("Cancel") }
            }
        )
    }

    var pendingExportCategories by remember { mutableStateOf<Set<com.openpos.app.data.BackupManager.BackupCategory>?>(null) }
    var showBackupCategoryDialog by remember { mutableStateOf(false) }
    var selectedBackupCategories by remember { mutableStateOf(com.openpos.app.data.BackupManager.BackupCategory.entries.toSet()) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        val cats = pendingExportCategories
        if (uri != null && cats != null) {
            scope.launch {
                app.backupManager.exportTo(context, uri, cats)
                statusMessage = "Backup saved."
            }
        }
        pendingExportCategories = null
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) pendingImportUri = uri
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Settings") }) }) { padding ->
        Column(
            Modifier
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text("Appearance", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = ThemeState.mode == mode,
                        onClick = {
                            ThemeState.mode = mode
                            SettingsPrefs.setThemeMode(context, mode)
                        },
                        label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("Accent color", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                AccentPreset.entries.forEach { preset ->
                    val selected = ThemeState.preset == preset
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(preset.swatch)
                                .border(
                                    width = if (selected) 3.dp else 0.dp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    shape = CircleShape
                                )
                                .clickable {
                                    ThemeState.preset = preset
                                    SettingsPrefs.setAccentPreset(context, preset)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = Color.White)
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            preset.label.substringBefore(" ("),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(Modifier.height(32.dp))
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))

            Text("Printer", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                "Thermal paper width, for the Bluetooth receipt printer button. " +
                    "Printing a full page on regular A4 paper (any Wi-Fi/USB printer, " +
                    "or \"Save as PDF\") is offered separately on each receipt and doesn't need this.",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = paperWidthMm == 58,
                    onClick = { paperWidthMm = 58; SettingsPrefs.setPaperWidthMm(context, 58) },
                    label = { Text("58mm (narrow)") }
                )
                FilterChip(
                    selected = paperWidthMm == 80,
                    onClick = { paperWidthMm = 80; SettingsPrefs.setPaperWidthMm(context, 80) },
                    label = { Text("80mm (wide)") }
                )
            }

            Spacer(Modifier.height(32.dp))
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))

            Text("Money", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                "Who owes this shop, who this shop owes, and advance orders paid for up front.",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onOpenCreditSales, modifier = Modifier.fillMaxWidth()) {
                Text("Credit, payables & advance orders")
            }

            Spacer(Modifier.height(32.dp))
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))

            Text("Customers", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onOpenCustomers, modifier = Modifier.fillMaxWidth()) {
                Text("Manage customers")
            }

            Spacer(Modifier.height(32.dp))
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))

            if (!isAdmin) {
                // Everything below this point is admin-only.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Lock, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Admin settings are locked", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Currency, business details, staff accounts, and backup/restore " +
                        "need an admin PIN.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { showAdminPinDialog = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Unlock with admin PIN")
                }
                Spacer(Modifier.height(16.dp))
            } else {
                Text("Currency symbol", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = currencySymbol,
                    onValueChange = {
                        currencySymbol = it
                        Money.symbol = it.ifBlank { "$" }
                        SettingsPrefs.setCurrencySymbol(context, it)
                    },
                    modifier = Modifier.fillMaxWidth(0.4f)
                )

                Spacer(Modifier.height(32.dp))
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))

                Text("Business details", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Printed on the header of every bill.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = businessName,
                    onValueChange = { businessName = it; SettingsPrefs.setBusinessName(context, it) },
                    label = { Text("Business name") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = businessAddress,
                    onValueChange = { businessAddress = it; SettingsPrefs.setBusinessAddress(context, it) },
                    label = { Text("Address") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = businessPhone,
                    onValueChange = { businessPhone = it; SettingsPrefs.setBusinessPhone(context, it) },
                    label = { Text("Phone") },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(32.dp))
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))

                Text("Bank names", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Shown as quick-pick buttons at checkout when payment is \"Bank transfer\". " +
                        "Edit this list to match the banks you actually deal with.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                FlowRowBanks(
                    banks = bankNames,
                    onRemove = { bank ->
                        bankNames = bankNames - bank
                        SettingsPrefs.setBankNames(context, bankNames)
                    }
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newBankText,
                        onValueChange = { newBankText = it },
                        label = { Text("Add a bank") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = {
                        if (newBankText.isNotBlank()) {
                            bankNames = bankNames + newBankText.trim()
                            SettingsPrefs.setBankNames(context, bankNames)
                            newBankText = ""
                        }
                    }) { Text("Add") }
                }

                Spacer(Modifier.height(32.dp))
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))

                Text("Bill customization", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Control how every receipt looks — the logo, the closing message, " +
                        "and which fields are printed or shown.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(12.dp))

                Text("Logo", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!businessLogoPath.isNullOrBlank()) {
                        Box(
                            Modifier
                                .size(64.dp)
                                .clip(MaterialTheme.shapes.small)
                        ) {
                            LocalProductImage(businessLogoPath, modifier = Modifier.fillMaxSize())
                        }
                        Spacer(Modifier.width(12.dp))
                    }
                    Column {
                        OutlinedButton(onClick = {
                            logoPickerLauncher.launch(
                                androidx.activity.result.PickVisualMediaRequest(
                                    ActivityResultContracts.PickVisualMedia.ImageOnly
                                )
                            )
                        }) {
                            Text(if (businessLogoPath.isNullOrBlank()) "Add logo" else "Replace logo")
                        }
                        if (!businessLogoPath.isNullOrBlank()) {
                            Spacer(Modifier.height(6.dp))
                            TextButton(onClick = {
                                ImageStore.delete(businessLogoPath)
                                businessLogoPath = null
                                SettingsPrefs.setBusinessLogoPath(context, null)
                            }) { Text("Remove logo") }
                        }
                    }
                }
                Text(
                    "Shown on the in-app receipt and the full-page (A4) bill. Thermal " +
                        "Bluetooth printers can't print images, so the logo is skipped there.",
                    style = MaterialTheme.typography.bodySmall
                )

                Spacer(Modifier.height(16.dp))
                Text("Footer message", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = footerMessage,
                    onValueChange = {
                        footerMessage = it
                        SettingsPrefs.setFooterMessage(context, it)
                    },
                    label = { Text("Shown at the bottom of every bill") },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(16.dp))
                Text("Fields shown on the bill", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(4.dp))

                @Composable
                fun billToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(label)
                        Switch(checked = checked, onCheckedChange = onChange)
                    }
                }

                billToggle("Business address", showBusinessAddressOnBill) {
                    showBusinessAddressOnBill = it
                    SettingsPrefs.setShowBusinessAddressOnBill(context, it)
                }
                billToggle("Business phone", showBusinessPhoneOnBill) {
                    showBusinessPhoneOnBill = it
                    SettingsPrefs.setShowBusinessPhoneOnBill(context, it)
                }
                billToggle("Customer name", showCustomerNameOnBill) {
                    showCustomerNameOnBill = it
                    SettingsPrefs.setShowCustomerNameOnBill(context, it)
                }
                billToggle("Staff name (\"Served by\")", showStaffNameOnBill) {
                    showStaffNameOnBill = it
                    SettingsPrefs.setShowStaffNameOnBill(context, it)
                }
                billToggle("Item notes", showItemNotesOnBill) {
                    showItemNotesOnBill = it
                    SettingsPrefs.setShowItemNotesOnBill(context, it)
                }
                billToggle("Total amount in words", showAmountInWordsOnBill) {
                    showAmountInWordsOnBill = it
                    SettingsPrefs.setShowAmountInWordsOnBill(context, it)
                }

                Spacer(Modifier.height(16.dp))
                Text("Text size", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("SMALL" to "Small", "MEDIUM" to "Normal", "LARGE" to "Large").forEach { (value, label) ->
                        FilterChip(
                            selected = billFontSize == value,
                            onClick = { billFontSize = value; SettingsPrefs.setBillFontSize(context, value) },
                            label = { Text(label) }
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                Text("Field order", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Move business address/phone and customer/staff name up or down — they're " +
                        "printed in this order on every bill.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                val fieldLabels = mapOf(
                    "ADDRESS" to "Business address",
                    "PHONE" to "Business phone",
                    "CUSTOMER" to "Customer name",
                    "STAFF" to "Staff name"
                )
                billFieldOrder.forEachIndexed { index, key ->
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(fieldLabels[key] ?: key)
                        Row {
                            IconButton(
                                enabled = index > 0,
                                onClick = {
                                    val newOrder = billFieldOrder.toMutableList()
                                    val tmp = newOrder[index - 1]
                                    newOrder[index - 1] = newOrder[index]
                                    newOrder[index] = tmp
                                    billFieldOrder = newOrder
                                    SettingsPrefs.setBillFieldOrder(context, newOrder)
                                }
                            ) { Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Move up") }
                            IconButton(
                                enabled = index < billFieldOrder.size - 1,
                                onClick = {
                                    val newOrder = billFieldOrder.toMutableList()
                                    val tmp = newOrder[index + 1]
                                    newOrder[index + 1] = newOrder[index]
                                    newOrder[index] = tmp
                                    billFieldOrder = newOrder
                                    SettingsPrefs.setBillFieldOrder(context, newOrder)
                                }
                            ) { Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Move down") }
                        }
                    }
                }

                Spacer(Modifier.height(32.dp))
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))

                Text("Staff accounts", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Optional, off by default. A local PIN only — there is no " +
                        "internet login involved. Admins get full access to these " +
                        "settings; cashiers only get the Sell screen until an admin " +
                        "unlocks this page for them.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = requireStaffPin,
                        onCheckedChange = {
                            requireStaffPin = it
                            SettingsPrefs.setRequireStaffPin(context, it)
                        }
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Require staff PIN to use this app")
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onOpenStaff, modifier = Modifier.fillMaxWidth()) {
                    Text("Manage staff")
                }
                if (requireStaffPin) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onLockNow, modifier = Modifier.fillMaxWidth()) {
                        Text("Lock now / switch user")
                    }
                }

                Spacer(Modifier.height(32.dp))
                HorizontalDivider()
                Spacer(Modifier.height(16.dp))

                Text("Backup & restore", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "This app has no account and no cloud sync. Everything is stored only " +
                        "on this device. Use these buttons to save a backup file yourself, " +
                        "or move your data to a new phone.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(16.dp))

                Button(
                    onClick = { showBackupCategoryDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Export backup file") }

                Spacer(Modifier.height(10.dp))

                OutlinedButton(
                    onClick = { importLauncher.launch(arrayOf("application/json")) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Import backup file") }

                statusMessage?.let {
                    Spacer(Modifier.height(12.dp))
                    Text(it, color = MaterialTheme.colorScheme.primary)
                }
            }

            Spacer(Modifier.height(32.dp))
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))
            Text(
                "OpenPOS is free, open-source point-of-sale software. " +
                    "No login, no subscription, no feature is ever locked behind payment.",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showBackupCategoryDialog) {
        AlertDialog(
            onDismissRequest = { showBackupCategoryDialog = false },
            title = { Text("What to include in this backup?") },
            text = {
                Column {
                    com.openpos.app.data.BackupManager.BackupCategory.entries.forEach { cat ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedBackupCategories = if (cat in selectedBackupCategories) {
                                        selectedBackupCategories - cat
                                    } else {
                                        selectedBackupCategories + cat
                                    }
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = cat in selectedBackupCategories,
                                onCheckedChange = {
                                    selectedBackupCategories = if (it) {
                                        selectedBackupCategories + cat
                                    } else {
                                        selectedBackupCategories - cat
                                    }
                                }
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(cat.label)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = selectedBackupCategories.isNotEmpty(),
                    onClick = {
                        pendingExportCategories = selectedBackupCategories
                        showBackupCategoryDialog = false
                        exportLauncher.launch("openpos-backup-${System.currentTimeMillis()}.json")
                    }
                ) { Text("Export") }
            },
            dismissButton = {
                TextButton(onClick = { showBackupCategoryDialog = false }) { Text("Cancel") }
            }
        )
    }

    pendingImportUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingImportUri = null },
            title = { Text("Replace all data?") },
            text = { Text("Importing a backup replaces everything currently stored in this app. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        app.backupManager.importFrom(context, uri)
                        statusMessage = "Backup restored."
                        pendingImportUri = null
                    }
                }) { Text("Replace data") }
            },
            dismissButton = {
                TextButton(onClick = { pendingImportUri = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun FlowRowBanks(banks: List<String>, onRemove: (String) -> Unit) {
    if (banks.isEmpty()) {
        Text("No banks added yet.", style = MaterialTheme.typography.bodySmall)
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        banks.forEach { bank ->
            InputChip(
                selected = false,
                onClick = {},
                label = { Text(bank) },
                trailingIcon = {
                    IconButton(onClick = { onRemove(bank) }, modifier = Modifier.size(18.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Remove $bank", modifier = Modifier.size(14.dp))
                    }
                }
            )
        }
    }
}
