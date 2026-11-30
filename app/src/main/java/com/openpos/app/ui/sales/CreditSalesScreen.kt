package com.openpos.app.ui.sales

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.openpos.app.data.entity.Sale
import com.openpos.app.ui.common.openPosApp
import com.openpos.app.util.DateFmt
import com.openpos.app.util.Money
import kotlinx.coroutines.launch

/**
 * Every sale still owed money — the "who owes us" list. Lets you record
 * a payment against one without opening the full receipt.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreditSalesScreen(onBack: () -> Unit, onOpenReceipt: (Long) -> Unit) {
    val app = openPosApp()
    val repository = app.repository
    val scope = rememberCoroutineScope()
    val dueSales by repository.observeCreditSales().collectAsState(initial = emptyList())
    var settlingSale by remember { mutableStateOf<Sale?>(null) }

    val totalDue = dueSales.sumOf { it.dueAmount }

    settlingSale?.let { sale ->
        var amountText by remember(sale.id) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { settlingSale = null },
            title = { Text("Record payment — ${sale.invoiceNo}") },
            text = {
                Column {
                    Text("Currently due: ${Money.format(sale.dueAmount)}")
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = { Text("Payment received") },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val amount = amountText.toDoubleOrNull() ?: 0.0
                    if (amount > 0) {
                        scope.launch {
                            repository.settlePayment(sale, amount)
                            settlingSale = null
                        }
                    }
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { settlingSale = null }) { Text("Cancel") }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Credit sales") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") }
                }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding)) {
            if (dueSales.isNotEmpty()) {
                Surface(tonalElevation = 2.dp) {
                    Row(
                        Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Total outstanding", fontWeight = FontWeight.Medium)
                        Text(Money.format(totalDue), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                    }
                }
                HorizontalDivider()
            }
            if (dueSales.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Nobody owes anything right now.")
                }
            } else {
                LazyColumn {
                    items(dueSales, key = { it.id }) { sale ->
                        ListItem(
                            headlineContent = { Text(sale.invoiceNo, fontWeight = FontWeight.Medium) },
                            supportingContent = {
                                Column {
                                    Text(DateFmt.full(sale.createdAt))
                                    if (!sale.customerName.isNullOrBlank()) Text("Customer: ${sale.customerName}")
                                    Text("Total ${Money.format(sale.total)} · Paid ${Money.format(sale.amountPaid)}")
                                }
                            },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(Money.format(sale.dueAmount), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                                    IconButton(onClick = { settlingSale = sale }) {
                                        Icon(Icons.Default.Payments, contentDescription = "Record payment")
                                    }
                                }
                            },
                            modifier = Modifier.clickable { onOpenReceipt(sale.id) }
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}
