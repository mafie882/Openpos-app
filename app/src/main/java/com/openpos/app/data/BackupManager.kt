package com.openpos.app.data

import android.content.Context
import android.net.Uri
import com.google.gson.GsonBuilder
import com.openpos.app.data.entity.*
import com.openpos.app.data.repository.PosRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStreamWriter
import java.io.InputStreamReader

/**
 * Exports / imports a single human-readable JSON file containing every
 * table in the database. This is the only "sync" this app has — a file
 * you choose to create and move yourself. Nothing is ever uploaded.
 */
class BackupManager(private val repository: PosRepository) {

    data class BackupFile(
        val formatVersion: Int = 4,
        val exportedAt: Long = System.currentTimeMillis(),
        val categories: List<Category>,
        val products: List<Product>,
        val sales: List<Sale>,
        val saleItems: List<SaleItem>,
        val expenses: List<Expense>,
        val expenseCategories: List<ExpenseCategory>,
        val stockMovements: List<StockMovement>,
        val customers: List<Customer> = emptyList(),
        val heldOrders: List<HeldOrder> = emptyList(),
        val refunds: List<Refund> = emptyList(),
        val refundItems: List<RefundItem> = emptyList(),
        val staff: List<StaffUser> = emptyList(),
        val quotations: List<Quotation> = emptyList(),
        val payables: List<Payable> = emptyList(),
        val advanceOrders: List<AdvanceOrder> = emptyList()
    )

    private val gson = GsonBuilder().setPrettyPrinting().create()

    /**
     * Whole tables an admin can choose to include or leave out of a backup
     * file. Credit/due, bank transfer and advance details all live as plain
     * columns on each [Sale] rather than their own tables, so they always
     * ride along with SALES — there's no sensible way to export "only the
     * due amounts" without the sales they belong to.
     */
    enum class BackupCategory(val label: String) {
        SALES("Sales (incl. credit/due, bank transfer, advance info)"),
        PRODUCTS("Products & inventory"),
        CUSTOMERS("Customers"),
        STAFF("Staff accounts"),
        EXPENSES("Expenses"),
        HELD_AND_QUOTES("Held orders & quotations"),
        ADVANCE_AND_PAYABLES("Advance orders & payables (money owed to others)")
    }

    suspend fun exportTo(context: Context, uri: Uri, categories: Set<BackupCategory> = BackupCategory.entries.toSet()) {
        val backup = BackupFile(
            categories = if (BackupCategory.PRODUCTS in categories) repository.allCategories() else emptyList(),
            products = if (BackupCategory.PRODUCTS in categories) repository.allProducts() else emptyList(),
            sales = if (BackupCategory.SALES in categories) repository.allSales() else emptyList(),
            saleItems = if (BackupCategory.SALES in categories) repository.allSaleItems() else emptyList(),
            expenses = if (BackupCategory.EXPENSES in categories) repository.allExpenses() else emptyList(),
            expenseCategories = if (BackupCategory.EXPENSES in categories) repository.allExpenseCategories() else emptyList(),
            stockMovements = if (BackupCategory.PRODUCTS in categories) repository.rawDb().stockMovementDao().getAll() else emptyList(),
            customers = if (BackupCategory.CUSTOMERS in categories) repository.allCustomers() else emptyList(),
            heldOrders = if (BackupCategory.HELD_AND_QUOTES in categories) repository.rawDb().heldOrderDao().getAll() else emptyList(),
            refunds = if (BackupCategory.SALES in categories) repository.rawDb().refundDao().getAll() else emptyList(),
            refundItems = if (BackupCategory.SALES in categories) repository.rawDb().refundItemDao().getAll() else emptyList(),
            staff = if (BackupCategory.STAFF in categories) repository.allStaff() else emptyList(),
            quotations = if (BackupCategory.HELD_AND_QUOTES in categories) repository.rawDb().quotationDao().getAll() else emptyList(),
            payables = if (BackupCategory.ADVANCE_AND_PAYABLES in categories) repository.rawDb().payableDao().getAll() else emptyList(),
            advanceOrders = if (BackupCategory.ADVANCE_AND_PAYABLES in categories) repository.rawDb().advanceOrderDao().getAll() else emptyList()
        )
        withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                OutputStreamWriter(out).use { writer -> gson.toJson(backup, writer) }
            }
        }
    }

    suspend fun importFrom(context: Context, uri: Uri) {
        val backup: BackupFile = withContext(Dispatchers.IO) {
            context.contentResolver.openInputStream(uri)?.use { input ->
                InputStreamReader(input).use { reader -> gson.fromJson(reader, BackupFile::class.java) }
            } ?: throw IllegalArgumentException("Could not read backup file")
        }

        repository.wipeAndRestore(
            categories = backup.categories,
            products = backup.products,
            sales = backup.sales,
            saleItems = backup.saleItems,
            expenses = backup.expenses,
            expenseCategories = backup.expenseCategories,
            stockMovements = backup.stockMovements,
            customers = backup.customers,
            heldOrders = backup.heldOrders,
            refunds = backup.refunds,
            refundItems = backup.refundItems,
            staff = backup.staff,
            quotations = backup.quotations,
            payables = backup.payables,
            advanceOrders = backup.advanceOrders
        )
    }
}
