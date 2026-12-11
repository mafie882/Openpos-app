package com.openpos.app.ui.sales

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.openpos.app.data.SettingsPrefs
import com.openpos.app.data.entity.DuePayment
import com.openpos.app.data.entity.Sale
import com.openpos.app.ui.cart.paymentMethods
import com.openpos.app.ui.common.openPosApp
import com.openpos.app.util.A4Printer
import com.openpos.app.util.BtPrinter
import com.openpos.app.util.DateFmt
import com.openpos.app.util.Money
import com.openpos.app.util.MoneyReceipt
import com.openpos.app.util.MoneyReceiptRender
import com.openpos.app.util.trimZeros
import kotlinx.coroutines.launch

/**
 * Shows a money receipt (advance deposit or due payment) with buttons to
 * print it on the Bluetooth thermal printer, print it full page (A4 / any
 * printer / Save as PDF), or share it as text.
 *
 * @param heading shown above the receipt, e.g. "Payment saved".
 */
@Composable
fun MoneyReceiptDialog(
    receipt: MoneyReceipt,
    onDismiss: () -> Unit,
    heading: String? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showPrinterPicker by remember { mutableStateOf(false) }

    if (showPrinterPicker) {
        PrinterPickerDialog(
            onDismiss = { showPrinterPicker = false },
            onPrinterChosen = { address ->
                showPrinterPicker = false
                scope.launch {
                    val bytes = MoneyReceiptRender.thermal(context, receipt)
                    val result = BtPrinter.print(context, address, bytes)
                    val msg = if (result.isSuccess) "Sent to printer" else "Couldn't reach printer"
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(heading ?: receipt.title.lowercase().replaceFirstChar { it.uppercase() }) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                MoneyReceiptPreview(receipt)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { showPrinterPicker = true },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Thermal")
                    }
                    OutlinedButton(
                        onClick = {
                            A4Printer.printHtml(context, receipt.number, MoneyReceiptRender.html(context, receipt))
                        },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("A4")
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, MoneyReceiptRender.text(context, receipt))
                        }
                        context.startActivity(Intent.createChooser(intent, "Share receipt"))
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Share as text")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

/** The receipt as it will print, roughly — so it can be checked before printing. */
@Composable
private fun MoneyReceiptPreview(r: MoneyReceipt) {
    Column(Modifier.fillMaxWidth()) {
        Text(r.number, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(DateFmt.full(r.createdAt), style = MaterialTheme.typography.bodySmall)
        if (!r.customerName.isNullOrBlank()) Text("Customer: ${r.customerName}")
        if (!r.staffName.isNullOrBlank()) Text("Received by: ${r.staffName}", style = MaterialTheme.typography.bodySmall)
        r.details.forEach { (label, value) ->
            Text("$label: $value", style = MaterialTheme.typography.bodyMedium)
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        r.lines.forEach { line ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                val weight = if (line.bold) FontWeight.Bold else FontWeight.Normal
                Text(line.label, fontWeight = weight)
                Text(Money.format(line.amount), fontWeight = weight)
            }
        }
        r.status?.let {
            Spacer(Modifier.height(6.dp))
            Text(
                it,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (r.statusIsDue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
            )
        }
        if (!r.note.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text("Note: ${r.note}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

/**
 * Records money received against a due bill: how much, how it was paid
 * (cash, card, bank transfer with the bank, mobile payment, other) and an
 * optional note. Calls [onReceived] with the saved payment, whose receipt
 * can then be printed.
 */
@Composable
fun ReceiveDuePaymentDialog(
    sale: Sale,
    staffId: Long?,
    staffName: String?,
    onDismiss: () -> Unit,
    onReceived: (DuePayment) -> Unit
) {
    val app = openPosApp()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val banks = remember { SettingsPrefs.bankNames(context) }
    var amountText by remember(sale.id) { mutableStateOf("") }
    var method by remember(sale.id) { mutableStateOf(paymentMethods.first()) }
    var bankName by remember(sale.id) { mutableStateOf("") }
    var note by remember(sale.id) { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val amount = amountText.toDoubleOrNull() ?: 0.0
    val tooMuch = amount > sale.dueAmount + 0.009
    val remainingAfter = (sale.dueAmount - amount).coerceAtLeast(0.0)

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Receive payment — ${sale.invoiceNo}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (!sale.customerName.isNullOrBlank()) Text("Customer: ${sale.customerName}")
                Text("Currently due: ${Money.format(sale.dueAmount)}", fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it; error = null },
                    label = { Text("Amount received") },
                    isError = tooMuch,
                    supportingText = {
                        when {
                            tooMuch -> Text("That's more than what's due.")
                            amount > 0 -> Text("Still due after this: ${Money.format(remainingAfter)}")
                            else -> {}
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(onClick = { amountText = sale.dueAmount.trimZeros(); error = null }) {
                    Text("Full amount (${Money.format(sale.dueAmount)})")
                }
                Spacer(Modifier.height(4.dp))
                Text("Paid by", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    paymentMethods.forEach { m ->
                        FilterChip(selected = method == m, onClick = { method = m }, label = { Text(m) })
                    }
                }
                if (method == "Bank transfer") {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        banks.forEach { bank ->
                            FilterChip(selected = bankName == bank, onClick = { bankName = bank }, label = { Text(bank) })
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = bankName,
                        onValueChange = { bankName = it },
                        label = { Text("Bank name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note (optional)") },
                    modifier = Modifier.fillMaxWidth()
                )
                error?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving && amount > 0 && !tooMuch,
                onClick = {
                    saving = true
                    scope.launch {
                        val saved = try {
                            app.repository.receiveDuePayment(
                                saleId = sale.id,
                                amount = amount,
                                paymentMethod = method,
                                bankName = if (method == "Bank transfer") bankName else null,
                                note = note,
                                staffId = staffId,
                                staffName = staffName
                            )
                        } catch (e: Exception) {
                            null
                        }
                        saving = false
                        if (saved != null) {
                            onReceived(saved)
                        } else {
                            error = "Couldn't save the payment. This bill may already be paid — close and check it."
                        }
                    }
                }
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = onDismiss) { Text("Cancel") }
        }
    )
}
