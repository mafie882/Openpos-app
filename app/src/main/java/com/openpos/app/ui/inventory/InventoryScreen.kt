package com.openpos.app.ui.inventory

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.openpos.app.data.entity.Product
import com.openpos.app.data.entity.StockMovement
import com.openpos.app.data.repository.STOCK_REASON_ADJUSTMENT
import com.openpos.app.ui.common.appViewModel
import com.openpos.app.ui.products.ProductViewModel
import com.openpos.app.util.DateFmt
import com.openpos.app.util.trimZeros
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryScreen(
    /** False for a cashier without the "restock" permission: stock is shown, but can't be added. */
    canRestock: Boolean = true,
    /** False for a cashier without the "correct stock counts" permission. */
    canCorrectStock: Boolean = true
) {
    val vm = appViewModel { app -> ProductViewModel(app.repository) }
    val products by vm.products.collectAsState()
    val movements by vm.recentMovements.collectAsState()
    val tracked = products.filter { it.isActive && it.trackStock }
    var restockTarget by remember { mutableStateOf<Product?>(null) }
    var countTarget by remember { mutableStateOf<Product?>(null) }
    var tab by remember { mutableIntStateOf(0) }

    Scaffold(topBar = { TopAppBar(title = { Text("Inventory") }) }) { padding ->
        Column(Modifier.padding(padding)) {
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("All stock") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Low stock") })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("History") })
            }

            val list = if (tab == 0) tracked else tracked.filter { it.stockQty <= it.lowStockThreshold }

            if (tab == 2) {
                StockHistory(movements, products)
            } else if (list.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(if (tab == 1) "Nothing is low on stock." else "No stock-tracked products yet.")
                }
            } else {
                LazyColumn {
                    items(list, key = { it.id }) { product ->
                        val low = product.stockQty <= product.lowStockThreshold
                        ListItem(
                            headlineContent = { Text(product.name) },
                            supportingContent = {
                                Text(
                                    "On hand: ${product.stockQty.trimZeros()} ${product.unit}",
                                    color = if (low) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (canCorrectStock) {
                                        TextButton(onClick = { countTarget = product }) { Text("Count") }
                                    }
                                    if (canRestock) {
                                        OutlinedButton(onClick = { restockTarget = product }) {
                                            Text("Restock")
                                        }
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

    restockTarget?.let { product ->
        RestockDialog(
            product = product,
            onDismiss = { restockTarget = null },
            onConfirm = { qty, note ->
                vm.restock(product, qty, note)
                restockTarget = null
            }
        )
    }

    countTarget?.let { target ->
        // Follow the live row, so a sale made while the dialog is open shows up in "In the app now".
        val live = products.firstOrNull { it.id == target.id } ?: target
        StockCountDialog(
            product = live,
            onDismiss = { countTarget = null },
            onConfirm = { counted, note ->
                vm.adjustStock(live, counted, note)
                countTarget = null
            }
        )
    }
}

@Composable
private fun RestockDialog(
    product: Product,
    onDismiss: () -> Unit,
    onConfirm: (Double, String?) -> Unit
) {
    var qtyText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Restock ${product.name}") },
        text = {
            Column {
                Text("Current stock: ${product.stockQty.trimZeros()}", fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it },
                    label = { Text("Quantity to add") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note (optional, e.g. supplier)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val qty = qtyText.toDoubleOrNull() ?: 0.0
                if (qty > 0) onConfirm(qty, note.ifBlank { null })
            }) { Text("Add stock") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/** Why a count is being corrected; the label is saved at the start of the stock movement's note. */
private val COUNT_REASONS = listOf("Stock count", "Damaged", "Lost / stolen", "Expired", "Other")

/**
 * Sets a product's stock to the number actually on the shelf. The difference
 * is logged as an "Adjustment" movement with the reason and note, so it shows
 * on the History tab.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StockCountDialog(
    product: Product,
    onDismiss: () -> Unit,
    onConfirm: (Double, String) -> Unit
) {
    var countText by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf(COUNT_REASONS.first()) }
    var note by remember { mutableStateOf("") }

    val counted = countText.trim().toDoubleOrNull()
    val valid = counted != null && counted >= 0
    val change = if (valid) counted!! - product.stockQty else 0.0
    val unchanged = valid && abs(change) < 0.0005

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Correct stock: ${product.name}") },
        text = {
            Column {
                Text(
                    "In the app now: ${product.stockQty.trimZeros()} ${product.unit}",
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = countText,
                    onValueChange = { countText = it },
                    label = { Text("Actual quantity on hand") },
                    suffix = { Text(product.unit) },
                    singleLine = true,
                    isError = countText.isNotBlank() && !valid,
                    supportingText = {
                        when {
                            countText.isBlank() -> Text("Type what you counted on the shelf")
                            !valid -> Text("Enter 0 or more")
                            unchanged -> Text("Matches the app — nothing to change")
                            else -> Text(
                                "Change: ${if (change > 0) "+" else "−"}${abs(change).trimZeros()} ${product.unit}",
                                color = if (change < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                Text("Reason", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(COUNT_REASONS) { r ->
                        FilterChip(
                            selected = reason == r,
                            onClick = { reason = r },
                            label = { Text(r) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note (optional)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid && !unchanged,
                onClick = {
                    val fullNote = if (note.isBlank()) reason else "$reason: ${note.trim()}"
                    onConfirm(counted!!, fullNote)
                }
            ) { Text("Save count") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/** Recent stock movements, newest first: sales, returns, restocks and count corrections. */
@Composable
private fun StockHistory(movements: List<StockMovement>, products: List<Product>) {
    if (movements.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No stock changes yet.")
        }
        return
    }
    val unitById = remember(products) { products.associate { it.id to it.unit } }
    LazyColumn {
        items(movements, key = { it.id }) { m ->
            val unit = unitById[m.productId].orEmpty()
            val sign = if (m.changeQty > 0) "+" else "−"
            ListItem(
                headlineContent = { Text(m.productName) },
                supportingContent = {
                    val reason = if (m.reason == STOCK_REASON_ADJUSTMENT) "Count correction" else m.reason
                    Text(
                        listOfNotNull(reason, m.note?.takeIf { it.isNotBlank() }, DateFmt.full(m.createdAt))
                            .joinToString(" · ")
                    )
                },
                trailingContent = {
                    Text(
                        "$sign${abs(m.changeQty).trimZeros()} $unit".trim(),
                        fontWeight = FontWeight.Medium,
                        color = if (m.changeQty < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    )
                }
            )
            HorizontalDivider()
        }
    }
}
