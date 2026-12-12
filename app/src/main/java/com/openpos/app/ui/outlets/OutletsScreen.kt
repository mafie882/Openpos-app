package com.openpos.app.ui.outlets

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.openpos.app.data.ShopIdentity
import com.openpos.app.data.outlets.OutletDays
import com.openpos.app.data.outlets.ShopFigures
import com.openpos.app.ui.common.appViewModel
import com.openpos.app.util.DateFmt
import com.openpos.app.util.Money
import com.openpos.app.util.trimZeros
import androidx.compose.ui.platform.LocalContext

/** One row of a list dialog: text on the left, a value on the right, optionally in the warning colour. */
private class DialogLine(val left: String, val right: String, val warn: Boolean = false)

/**
 * The main shop's view of every shop: this shop and each outlet side by side,
 * and all of them added together, for a day, a week or a month. The outlets'
 * numbers come from the end-of-day files imported here; nothing is ever sent
 * or fetched by the app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OutletsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val vm = appViewModel { app -> OutletsViewModel(app.repository, app) }
    var dialogTitle by remember { mutableStateOf<String?>(null) }
    var dialogLines by remember { mutableStateOf<List<DialogLine>>(emptyList()) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.importFiles(uris)
    }

    dialogTitle?.let { title ->
        AlertDialog(
            onDismissRequest = { dialogTitle = null },
            title = { Text(title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (dialogLines.isEmpty()) Text("Nothing to show.")
                    dialogLines.forEach { line ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                line.left,
                                modifier = Modifier.weight(1f),
                                color = if (line.warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                line.right,
                                fontWeight = FontWeight.Medium,
                                color = if (line.warn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dialogTitle = null }) { Text("Close") } }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Outlets") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Button(
                    onClick = { picker.launch(arrayOf("*/*")) },
                    enabled = !vm.importing,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Import day files from outlets") }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Each outlet sends one file at the end of its day (Settings > Shops > Send day to main shop). " +
                        "Pick the files here. Importing a day again replaces it, so nothing is counted twice.",
                    style = MaterialTheme.typography.bodySmall
                )
                if (vm.importing) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
            if (vm.importLines.isNotEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            vm.importLines.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutletPeriod.entries.forEach { option ->
                        FilterChip(
                            selected = vm.period == option,
                            onClick = { vm.selectPeriod(option) },
                            label = { Text(option.label) }
                        )
                    }
                }
            }
            if (vm.loading && vm.allShops == null) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            }
            if (vm.outlets.isEmpty() && !vm.loading) {
                item {
                    Text(
                        "No outlet files yet. The figures below are this shop's own until you import some.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            vm.allShops?.let { all ->
                if (vm.outlets.isNotEmpty()) {
                    item { ShopCard("All shops together", "This shop and ${vm.outlets.size} outlet(s)", all) {} }
                }
            }
            vm.thisShop?.let { own ->
                item { ShopCard(ShopIdentity.displayName(context) + " (main shop)", null, own) {} }
            }
            items(vm.outlets.size) { index ->
                val outlet = vm.outlets[index]
                ShopCard("${outlet.name} (${outlet.code})", null, outlet.figures) {
                    Text(
                        "Files received for ${outlet.daysReceived} of ${outlet.periodDays} day(s).",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (outlet.missingDays.isNotEmpty()) {
                        Text(
                            "Not received yet: " + outlet.missingDays.joinToString(", ") { day ->
                                OutletDays.startOf(day)?.let { DateFmt.day(it) } ?: day
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    val asOf = outlet.latestExportedAt?.let { "as of " + DateFmt.full(it) } ?: "no file yet"
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            dialogTitle = "Customers who owe ${outlet.code}, $asOf"
                            dialogLines = outlet.dues.map {
                                DialogLine(
                                    listOf(it.customerName?.takeIf { n -> n.isNotBlank() } ?: "No name", it.invoiceNo.orEmpty())
                                        .filter { part -> part.isNotBlank() }.joinToString(" · "),
                                    Money.format(it.dueAmount ?: 0.0)
                                )
                            }
                        }) { Text("Who owes") }
                        OutlinedButton(onClick = {
                            dialogTitle = "Stock at ${outlet.code}, $asOf"
                            dialogLines = outlet.stock
                                .sortedBy { it.name.orEmpty().lowercase() }
                                .map {
                                    val qty = it.qty ?: 0.0
                                    DialogLine(
                                        it.name.orEmpty().ifBlank { "(no name)" },
                                        qty.trimZeros() + " " + it.unit.orEmpty(),
                                        warn = qty <= (it.lowAt ?: 0.0)
                                    )
                                }
                        }) { Text("Stock") }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun ShopCard(
    title: String,
    subtitle: String?,
    figures: ShopFigures,
    extra: @Composable ColumnScope.() -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Spacer(Modifier.height(4.dp))
            FigureRow("Bills", figures.saleCount.toString())
            FigureRow("Sales", Money.format(figures.totalSales))
            FigureRow("Cost of goods", Money.format(figures.cost))
            FigureRow("Gross profit", Money.format(figures.grossProfit))
            FigureRow("Expenses", Money.format(figures.expenses))
            FigureRow("Net profit", Money.format(figures.netProfit), bold = true)
            Spacer(Modifier.height(4.dp))
            FigureRow("Discounts given", Money.format(figures.discounts))
            FigureRow("Refunds given", Money.format(figures.refunds))
            FigureRow("Due payments received", Money.format(figures.dueCollected))
            FigureRow(
                "Customers owe now",
                Money.format(figures.owedNow) + if (figures.owedCount > 0) " (${figures.owedCount} bills)" else ""
            )
            val payments = figures.paymentList()
            if (payments.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("Money taken at the till", style = MaterialTheme.typography.labelLarge)
                payments.forEach { (method, amount) -> FigureRow(method, Money.format(amount)) }
            }
            val top = figures.topProducts()
            if (top.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("Top products", style = MaterialTheme.typography.labelLarge)
                top.forEach { (name, amount) -> FigureRow(name, Money.format(amount)) }
            }
            Spacer(Modifier.height(4.dp))
            extra()
        }
    }
}

@Composable
private fun FigureRow(label: String, value: String, bold: Boolean = false) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f), fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
        Spacer(Modifier.width(12.dp))
        Text(value, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium)
    }
}
