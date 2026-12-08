package com.openpos.app.ui.reports

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.openpos.app.data.ChargeCodec
import com.openpos.app.data.repository.PosRepository
import com.openpos.app.util.DateFmt
import com.openpos.app.util.Money
import kotlinx.coroutines.launch

enum class ReportRange(val label: String, val days: Int) {
    DAY("Today", 1),
    WEEK("7 days", 7),
    MONTH("30 days", 30),
    QUARTER("90 days", 90),
    YEAR("365 days", 365)
}

data class DayPoint(val label: String, val sales: Double, val expenses: Double)

data class ReportSummary(
    val totalSales: Double = 0.0,
    val totalCostOfGoods: Double = 0.0,
    val totalDiscounts: Double = 0.0,
    val totalExpenses: Double = 0.0,
    val grossProfit: Double = 0.0,
    val netProfit: Double = 0.0,
    val saleCount: Int = 0,
    val points: List<DayPoint> = emptyList(),
    val topProducts: List<Pair<String, Double>> = emptyList(),
    /** How money actually came in during the period: "Cash", "Card", "Bank transfer (X Bank)", etc, each with the amount received. */
    val paymentBreakdown: List<Pair<String, Double>> = emptyList(),
    /** Total still owed by customers on sales made during this period (due/credit). */
    val outstandingDue: Double = 0.0,
    /** Advance payments received on new advance orders placed during this period. */
    val totalAdvanceReceived: Double = 0.0
)

class ReportsViewModel(private val repository: PosRepository) : ViewModel() {
    var range by mutableStateOf(ReportRange.WEEK)
        private set

    /** A custom day count (1-365) picked by the admin, used instead of [range] when non-null. */
    var customDays by mutableStateOf<Int?>(null)
        private set

    var summary by mutableStateOf(ReportSummary())
        private set

    init {
        load()
    }

    val periodLabel: String
        get() = customDays?.let { "$it days" } ?: range.label

    private fun activeDays(): Int = customDays ?: range.days

    fun selectRange(newRange: ReportRange) {
        range = newRange
        customDays = null
        load()
    }

    fun selectCustomDays(days: Int) {
        customDays = days.coerceIn(1, 365)
        load()
    }

    /** Builds a flat table (header row + one row per sale) for the current range, for exporting. */
    suspend fun buildReportRows(): List<List<String>> {
        val days = activeDays()
        val from = DateFmt.daysAgo(days - 1)
        val to = System.currentTimeMillis()
        val sales = repository.salesBetween(from, to)

        val header = listOf(
            "Invoice", "Date", "Customer", "Staff", "Payment method", "Bank",
            "Subtotal", "Discount", "Tax", "Extra charges", "Round off",
            "Total", "Paid", "Due", "Status"
        )
        val rows = mutableListOf(header)
        sales.forEach { s ->
            val extraTotal = ChargeCodec.decode(s.extraChargesJson).sumOf { it.amount }
            rows.add(
                listOf(
                    s.invoiceNo,
                    DateFmt.full(s.createdAt),
                    s.customerName ?: "",
                    s.staffName ?: "",
                    s.paymentMethod,
                    s.bankName ?: "",
                    Money.format(s.subTotal),
                    Money.format(s.discountAmount),
                    Money.format(s.taxAmount),
                    Money.format(extraTotal),
                    Money.format(s.roundOffAdjustment),
                    Money.format(s.total),
                    Money.format(s.amountPaid),
                    Money.format(s.dueAmount),
                    if (s.isPaid) "Paid" else "Due"
                )
            )
        }
        return rows
    }

    private fun load() {
        viewModelScope.launch {
            val days = activeDays()
            val from = DateFmt.daysAgo(days - 1)
            val to = System.currentTimeMillis()

            val sales = repository.salesBetween(from, to)
            val expenses = repository.expensesBetween(from, to)

            val itemsBySale = mutableMapOf<Long, List<com.openpos.app.data.entity.SaleItem>>()
            for (sale in sales) {
                itemsBySale[sale.id] = repository.getSaleItems(sale.id)
            }
            val allItems = itemsBySale.values.flatten()

            val totalSales = sales.sumOf { it.total }
            val totalDiscounts = sales.sumOf { it.discountAmount }
            val totalCostOfGoods = allItems.sumOf { it.quantity * it.unitCost }
            val totalExpenses = expenses.sumOf { it.amount }
            val grossProfit = totalSales - totalCostOfGoods
            val netProfit = grossProfit - totalExpenses

            val points = (0 until days).map { i ->
                val dayStart = DateFmt.daysAgo(days - 1 - i)
                val dayEnd = dayStart + 24 * 60 * 60 * 1000
                val daySales = sales.filter { it.createdAt in dayStart until dayEnd }.sumOf { it.total }
                val dayExpenses = expenses.filter { it.createdAt in dayStart until dayEnd }.sumOf { it.amount }
                DayPoint(label = DateFmt.day(dayStart).substringBefore(" "), sales = daySales, expenses = dayExpenses)
            }

            val topProducts = allItems
                .groupBy { it.productName }
                .mapValues { (_, items) -> items.sumOf { it.quantity * it.unitPrice - it.lineDiscount } }
                .toList()
                .sortedByDescending { it.second }
                .take(5)

            val paymentBreakdown = sales
                .groupBy { sale ->
                    if (sale.paymentMethod == "Bank transfer" && !sale.bankName.isNullOrBlank()) {
                        "Bank transfer (${sale.bankName})"
                    } else {
                        sale.paymentMethod
                    }
                }
                .mapValues { (_, group) -> group.sumOf { it.amountPaid } }
                .toList()
                .sortedByDescending { it.second }

            val outstandingDue = sales.sumOf { it.dueAmount }
            val advanceOrders = repository.rawDb().advanceOrderDao().getAll()
                .filter { it.createdAt in from until to + 1 }
            val totalAdvanceReceived = advanceOrders.sumOf { it.advanceAmount }

            summary = ReportSummary(
                totalSales = totalSales,
                totalCostOfGoods = totalCostOfGoods,
                totalDiscounts = totalDiscounts,
                totalExpenses = totalExpenses,
                grossProfit = grossProfit,
                netProfit = netProfit,
                saleCount = sales.size,
                points = points,
                topProducts = topProducts,
                paymentBreakdown = paymentBreakdown,
                outstandingDue = outstandingDue,
                totalAdvanceReceived = totalAdvanceReceived
            )
        }
    }
}
