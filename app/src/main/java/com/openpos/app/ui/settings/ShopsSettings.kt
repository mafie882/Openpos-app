package com.openpos.app.ui.settings

import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.openpos.app.data.ShopIdentity
import com.openpos.app.data.ShopMode
import com.openpos.app.data.outlets.OutletDayBuilder
import com.openpos.app.data.outlets.OutletDays
import com.openpos.app.ui.common.openPosApp
import com.openpos.app.util.DateFmt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val HALF_DAY = 12L * 60 * 60 * 1000

/**
 * Settings > Shops: which shop this phone is (single shop, main shop or
 * outlet), its code and name, and, on an outlet, the button that makes the
 * end-of-day file for the main shop. Admin-only, like the rest of the
 * business settings.
 *
 * [refreshKey] changes after a backup restore, so the fields re-read what was
 * restored; [onChanged] tells Settings the shop was saved.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShopsSettingsSection(refreshKey: Int, onChanged: () -> Unit) {
    val context = LocalContext.current
    val app = openPosApp()
    val scope = rememberCoroutineScope()

    var savedMode by remember(refreshKey) { mutableStateOf(ShopIdentity.mode(context)) }
    var mode by remember(refreshKey) { mutableStateOf(ShopIdentity.mode(context)) }
    var code by remember(refreshKey) { mutableStateOf(ShopIdentity.code(context)) }
    var name by remember(refreshKey) { mutableStateOf(ShopIdentity.name(context)) }
    var message by remember { mutableStateOf<String?>(null) }

    var day by remember { mutableStateOf(OutletDays.dayString(DateFmt.daysAgo(0) + HALF_DAY)) }
    var showPicker by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var sendStatus by remember { mutableStateOf<String?>(null) }
    var sendFailed by remember { mutableStateOf(false) }

    if (showPicker) {
        val pickerState = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(
                    enabled = pickerState.selectedDateMillis != null,
                    onClick = {
                        val picked = pickerState.selectedDateMillis
                        if (picked != null) {
                            val chosen = OutletDays.dayString(DateFmt.localDayStartFromUtc(picked) + HALF_DAY)
                            val today = OutletDays.dayString(DateFmt.daysAgo(0) + HALF_DAY)
                            if (chosen > today) {
                                sendFailed = true
                                sendStatus = "That day hasn't happened yet."
                            } else {
                                day = chosen
                                sendStatus = null
                            }
                        }
                        showPicker = false
                    }
                ) { Text("Use this day") }
            },
            dismissButton = { TextButton(onClick = { showPicker = false }) { Text("Cancel") } }
        ) {
            DatePicker(state = pickerState)
        }
    }

    Text("Shops", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(4.dp))
    Text(
        "For a business with a main shop and outlets. Each outlet sends its day to the main " +
            "shop as a file you move yourself (WhatsApp, Bluetooth, a cable or a cloud folder); " +
            "the app never sends anything. The shop's code starts its bill numbers, like OUT1-000123, " +
            "so bills from different shops never clash. Leave this on \"Single shop\" if you have one shop.",
        style = MaterialTheme.typography.bodySmall
    )
    Spacer(Modifier.height(8.dp))
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ShopMode.entries.forEach { option ->
            FilterChip(
                selected = mode == option,
                onClick = { mode = option; message = null },
                label = { Text(option.label) }
            )
        }
    }
    if (mode != ShopMode.SINGLE) {
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = code,
            onValueChange = { code = ShopIdentity.cleanCode(it); message = null },
            label = { Text("Shop code (2-6 letters or digits)") },
            placeholder = { Text(if (mode == ShopMode.MAIN) "MAIN" else "OUT1") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = name,
            onValueChange = { name = it; message = null },
            label = { Text("Shop name (shown on the main shop's screen)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            "Give each shop its own code. Two shops with the same code would overwrite each other's files at the main shop.",
            style = MaterialTheme.typography.bodySmall
        )
    }
    Spacer(Modifier.height(8.dp))
    val unchanged = mode == savedMode && (mode == ShopMode.SINGLE ||
        (code == ShopIdentity.code(context) && name.trim() == ShopIdentity.name(context)))
    Button(
        enabled = !unchanged && (mode == ShopMode.SINGLE || ShopIdentity.isValidCode(code)),
        onClick = {
            ShopIdentity.save(context, mode, code, name)
            savedMode = mode
            message = if (mode == ShopMode.SINGLE) {
                "Saved. New bills start with INV again."
            } else {
                "Saved. New bills start with $code-. Bills already made keep their numbers."
            }
            onChanged()
        }
    ) { Text("Save shop") }
    message?.let {
        Spacer(Modifier.height(4.dp))
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    }

    when (savedMode) {
        ShopMode.OUTLET -> {
            Spacer(Modifier.height(20.dp))
            Text("Send day to main shop", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                "At the end of the day: one file with that day's bills, refunds, due payments, expenses " +
                    "and new customers, plus what customers owe and what's in stock right now. " +
                    "Send it even on a day with no sales, so the main shop can see it wasn't missed.",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val today = OutletDays.dayString(DateFmt.daysAgo(0) + HALF_DAY)
                val yesterday = OutletDays.dayString(DateFmt.daysAgo(1) + HALF_DAY)
                FilterChip(selected = day == today, onClick = { day = today; sendStatus = null }, label = { Text("Today") })
                FilterChip(selected = day == yesterday, onClick = { day = yesterday; sendStatus = null }, label = { Text("Yesterday") })
                FilterChip(
                    selected = day != today && day != yesterday,
                    onClick = { showPicker = true },
                    label = { Text("Other day") }
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Day: " + (OutletDays.startOf(day)?.let { DateFmt.day(it) } ?: day),
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(8.dp))
            Button(
                enabled = !sending,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    sending = true
                    sendStatus = null
                    scope.launch {
                        try {
                            val built = OutletDayBuilder.build(context, app.repository, day)
                            val file = withContext(Dispatchers.IO) { OutletDayBuilder.writeToCache(context, built) }
                            val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/json"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                putExtra(Intent.EXTRA_SUBJECT, "OpenPOS ${built.shopCode} ${built.day}")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(intent, "Send day to main shop"))
                            sendFailed = false
                            sendStatus = "File made: ${built.sales.orEmpty().size} bills, " +
                                "${built.expenses.orEmpty().size} expenses, ${built.duePayments.orEmpty().size} due payments, " +
                                "${built.stock.orEmpty().size} products in stock."
                        } catch (e: Exception) {
                            sendFailed = true
                            sendStatus = "Couldn't make the file: ${e.message ?: e.javaClass.simpleName}"
                        } finally {
                            sending = false
                        }
                    }
                }
            ) { Text("Make the file and send it") }
            if (sending) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            sendStatus?.let {
                Spacer(Modifier.height(4.dp))
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (sendFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }
        }
        ShopMode.MAIN -> {
            Spacer(Modifier.height(8.dp))
            Text(
                "This is the main shop. Open \"Outlets\" higher up in Settings to import the outlets' " +
                    "day files and see every shop's figures.",
                style = MaterialTheme.typography.bodySmall
            )
        }
        ShopMode.SINGLE -> Unit
    }
}
