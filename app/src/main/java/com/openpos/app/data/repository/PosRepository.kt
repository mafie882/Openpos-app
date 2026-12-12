package com.openpos.app.data.repository

import androidx.room.withTransaction
import com.openpos.app.data.AppDatabase
import com.openpos.app.data.ChargeCodec
import com.openpos.app.data.ResolvedCharge
import com.openpos.app.data.entity.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.random.Random

/** Most copies one "Duplicate product" action may create. */
const val MAX_PRODUCT_COPIES = 50

/** [StockMovement.reason] for a stock-count correction (see PosRepository.adjustStock). */
const val STOCK_REASON_ADJUSTMENT = "Adjustment"

/** A trailing "(copy)" / "(copy 3)" on a name, stripped so copying a copy doesn't pile up suffixes. */
private val COPY_SUFFIX = Regex("""\s*\(copy(?: \d+)?\)\s*$""", RegexOption.IGNORE_CASE)

/**
 * Single access point for all local data. No network calls anywhere
 * in this class on purpose — everything reads/writes the local Room DB.
 */
class PosRepository(private val db: AppDatabase) {

    /**
     * What new invoice numbers start with: "INV" for a single shop, or this
     * shop's code (see ShopIdentity). A function, so a change in Settings
     * applies to the very next sale.
     */
    var invoicePrefix: () -> String = { "INV" }

    // ---- Categories ----
    fun observeCategories(): Flow<List<Category>> = db.categoryDao().observeAll()
    suspend fun allCategories() = db.categoryDao().getAll()
    suspend fun saveCategory(category: Category) =
        if (category.id == 0L) db.categoryDao().insert(category) else {
            db.categoryDao().update(category); category.id
        }
    suspend fun deleteCategory(category: Category) = db.categoryDao().delete(category)

    // ---- Products ----
    fun observeActiveProducts(): Flow<List<Product>> = db.productDao().observeActive()
    fun observeAllProducts(): Flow<List<Product>> = db.productDao().observeAll()
    fun observeLowStock(): Flow<List<Product>> = db.productDao().observeLowStock()
    suspend fun allProducts() = db.productDao().getAll()
    suspend fun getProduct(id: Long) = db.productDao().getById(id)
    suspend fun getProductByBarcode(barcode: String) = db.productDao().getByBarcode(barcode)

    suspend fun saveProduct(product: Product): Long =
        if (product.id == 0L) db.productDao().insert(product) else {
            db.productDao().update(product); product.id
        }

    suspend fun deleteProduct(product: Product) = db.productDao().delete(product)

    /**
     * Makes [copies] new products from [source] — same price, cost, tax,
     * unit, category and so on — so the same details don't have to be typed
     * again. Returns the new ids in order.
     *
     * - Names are "<name> (copy)", "<name> (copy 2)", … skipping any already
     *   in use, so copies are easy to tell apart and to search for.
     * - SKU and barcode are left blank: they identify ONE product, and two
     *   products with the same barcode would make scanning ambiguous.
     * - Stock starts at 0 unless [copyStock], so copying never silently
     *   inflates what the shop thinks it has.
     * - [copyImage] gives each copy its own photo file (see ImageStore.duplicate),
     *   so changing or removing one photo can't blank another product's.
     */
    suspend fun duplicateProduct(
        source: Product,
        copies: Int,
        copyStock: Boolean,
        copyImage: (String?) -> String?
    ): List<Long> = withContext(Dispatchers.IO) {
        val takenNames = db.productDao().getAll().map { it.name.trim().lowercase() }.toMutableSet()
        val baseName = source.name.replace(COPY_SUFFIX, "").trim().ifBlank { source.name }
        val ids = mutableListOf<Long>()
        db.withTransaction {
            repeat(copies.coerceIn(1, MAX_PRODUCT_COPIES)) {
                val name = nextCopyName(baseName, takenNames)
                takenNames.add(name.lowercase())
                ids += db.productDao().insert(
                    source.copy(
                        id = 0,
                        name = name,
                        sku = null,
                        barcode = null,
                        stockQty = if (copyStock) source.stockQty else 0.0,
                        imageUri = copyImage(source.imageUri)
                    )
                )
            }
        }
        ids
    }

    private fun nextCopyName(baseName: String, takenLowercase: Set<String>): String {
        var n = 1
        var candidate = "$baseName (copy)"
        while (candidate.lowercase() in takenLowercase) {
            n++
            candidate = "$baseName (copy $n)"
        }
        return candidate
    }

    suspend fun restock(product: Product, addQty: Double, note: String?) {
        db.productDao().adjustStock(product.id, addQty)
        db.stockMovementDao().insert(
            StockMovement(
                productId = product.id,
                productName = product.name,
                changeQty = addQty,
                reason = "Restock",
                note = note,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    /**
     * Sets [product]'s stock to [newQty] — after a physical count, or for
     * damaged, lost or expired stock — and logs the difference as an
     * "Adjustment" stock movement. The current stock is read fresh inside the
     * transaction, so a sale made while the count dialog was open can't make
     * the logged difference wrong. Returns the change applied (0.0 = the count
     * already matched, so nothing was written).
     */
    suspend fun adjustStock(product: Product, newQty: Double, note: String?): Double = db.withTransaction {
        val current = db.productDao().getById(product.id) ?: return@withTransaction 0.0
        val delta = newQty - current.stockQty
        if (abs(delta) < 0.0005) return@withTransaction 0.0
        db.productDao().adjustStock(current.id, delta)
        db.stockMovementDao().insert(
            StockMovement(
                productId = current.id,
                productName = current.name,
                changeQty = delta,
                reason = STOCK_REASON_ADJUSTMENT,
                note = note,
                createdAt = System.currentTimeMillis()
            )
        )
        delta
    }

    fun observeRecentStockMovements(): Flow<List<StockMovement>> = db.stockMovementDao().observeRecent()

    // ---- Sales (checkout) ----
    data class CartLine(
        val product: Product?,
        val name: String,
        val quantity: Double,
        val unitPrice: Double,
        val unitCost: Double,
        val taxPercent: Double,
        val lineDiscount: Double,
        val unit: String = "pcs",
        val note: String? = null,
        val sourcedFromShop: String? = null
    ) {
        val lineSubtotal get() = quantity * unitPrice
        val lineTax get() = (lineSubtotal - lineDiscount) * (taxPercent / 100.0)
        val lineTotal get() = lineSubtotal - lineDiscount + lineTax
    }

    suspend fun completeSale(
        lines: List<CartLine>,
        discountAmount: Double,
        amountPaid: Double,
        paymentMethod: String,
        customerName: String?,
        note: String?,
        customerId: Long? = null,
        staffId: Long? = null,
        staffName: String? = null,
        extraCharges: List<ResolvedCharge> = emptyList(),
        roundOffAdjustment: Double = 0.0,
        bankName: String? = null
    ): Long {
        val subTotal = lines.sumOf { it.lineSubtotal }
        val taxAmount = lines.sumOf { it.lineTax }
        val extraChargesTotal = extraCharges.sumOf { it.amount }
        val total = (subTotal - discountAmount + taxAmount + extraChargesTotal + roundOffAdjustment)
            .coerceAtLeast(0.0)
        val invoiceNo = generateInvoiceNo()
        // Paying less than the total is allowed on purpose — that's a
        // credit/due sale, not an error. amountPaid is clamped so a typo
        // can never create a *negative* due amount.
        val dueAmount = (total - amountPaid).coerceAtLeast(0.0)

        val sale = Sale(
            invoiceNo = invoiceNo,
            createdAt = System.currentTimeMillis(),
            subTotal = subTotal,
            discountAmount = discountAmount,
            taxAmount = taxAmount,
            total = total,
            amountPaid = amountPaid,
            changeDue = (amountPaid - total).coerceAtLeast(0.0),
            paymentMethod = paymentMethod,
            customerName = customerName,
            note = note,
            customerId = customerId,
            staffId = staffId,
            staffName = staffName,
            extraChargesJson = if (extraCharges.isEmpty()) null else ChargeCodec.encode(extraCharges),
            roundOffAdjustment = roundOffAdjustment,
            bankName = bankName,
            dueAmount = dueAmount,
            isPaid = dueAmount <= 0.009
        )
        val saleId = db.saleDao().insert(sale)

        for (line in lines) {
            db.saleItemDao().insert(
                SaleItem(
                    saleId = saleId,
                    productId = line.product?.id,
                    productName = line.name,
                    quantity = line.quantity,
                    unitPrice = line.unitPrice,
                    unitCost = line.unitCost,
                    taxPercent = line.taxPercent,
                    lineDiscount = line.lineDiscount,
                    unit = line.unit,
                    note = line.note,
                    sourcedFromShop = line.sourcedFromShop
                )
            )
            val product = line.product
            if (product != null && product.trackStock) {
                db.productDao().adjustStock(product.id, -line.quantity)
                db.stockMovementDao().insert(
                    StockMovement(
                        productId = product.id,
                        productName = product.name,
                        changeQty = -line.quantity,
                        reason = "Sale",
                        note = "Invoice $invoiceNo",
                        createdAt = sale.createdAt
                    )
                )
            }
        }
        return saleId
    }

    private suspend fun generateInvoiceNo(): String {
        val count = db.saleDao().count() + 1
        val suffix = Random.nextInt(100, 999)
        return String.format(Locale.US, "%s-%06d-%d", invoicePrefix(), count, suffix)
    }

    fun observeSales(): Flow<List<Sale>> = db.saleDao().observeAll()
    suspend fun getSale(id: Long) = db.saleDao().getById(id)
    suspend fun getSaleItems(saleId: Long) = db.saleItemDao().getForSale(saleId)
    suspend fun salesBetween(from: Long, to: Long) = db.saleDao().getBetween(from, to)
    suspend fun allSales() = db.saleDao().getAll()
    suspend fun allSaleItems() = db.saleItemDao().getAll()

    /** All sales still owed, oldest first — the "who owes us money" list. */
    fun observeCreditSales(): Flow<List<Sale>> = db.saleDao().observeDue()

    // ---- Due payments (money received later against a credit / due sale) ----
    fun observeDuePayments(): Flow<List<DuePayment>> = db.duePaymentDao().observeAll()
    suspend fun duePaymentsForSale(saleId: Long) = db.duePaymentDao().getForSale(saleId)
    suspend fun duePaymentsBetween(from: Long, to: Long) = db.duePaymentDao().getBetween(from, to)
    suspend fun allDuePayments() = db.duePaymentDao().getAll()

    /**
     * Records a payment received against an outstanding credit sale: reduces
     * [Sale.dueAmount], bumps [Sale.amountPaid], flips [Sale.isPaid] once
     * nothing is owed, and saves a [DuePayment] row (with its own receipt
     * number) so the payment shows on the bill and can be printed.
     *
     * The sale is read fresh inside the transaction, so a payment recorded
     * from another screen a moment earlier can't be counted twice. The amount
     * is capped at what's due, so the due amount never goes below zero.
     * Returns the saved payment, or null if nothing was due (or [amount] ≤ 0).
     */
    suspend fun receiveDuePayment(
        saleId: Long,
        amount: Double,
        paymentMethod: String,
        bankName: String?,
        note: String?,
        staffId: Long?,
        staffName: String?
    ): DuePayment? = db.withTransaction {
        val sale = db.saleDao().getById(saleId) ?: return@withTransaction null
        val applied = amount.coerceIn(0.0, sale.dueAmount)
        if (applied <= 0.0) return@withTransaction null
        val remaining = sale.dueAmount - applied
        val newDue = if (remaining <= 0.009) 0.0 else remaining
        db.saleDao().update(
            sale.copy(
                dueAmount = newDue,
                amountPaid = sale.amountPaid + applied,
                isPaid = newDue <= 0.009
            )
        )
        val payment = DuePayment(
            saleId = sale.id,
            receiptNo = String.format(Locale.US, "PAY-%06d", db.duePaymentDao().count() + 1),
            amount = applied,
            dueBefore = sale.dueAmount,
            paymentMethod = paymentMethod,
            bankName = bankName?.trim()?.ifBlank { null },
            note = note?.trim()?.ifBlank { null },
            staffId = staffId,
            staffName = staffName,
            createdAt = System.currentTimeMillis()
        )
        payment.copy(id = db.duePaymentDao().insert(payment))
    }

    // ---- Expenses ----
    fun observeExpenses(): Flow<List<Expense>> = db.expenseDao().observeAll()
    suspend fun allExpenses() = db.expenseDao().getAll()
    suspend fun expensesBetween(from: Long, to: Long) = db.expenseDao().getBetween(from, to)
    suspend fun saveExpense(expense: Expense) =
        if (expense.id == 0L) db.expenseDao().insert(expense) else {
            db.expenseDao().update(expense); expense.id
        }
    suspend fun deleteExpense(expense: Expense) = db.expenseDao().delete(expense)

    fun observeExpenseCategories(): Flow<List<ExpenseCategory>> = db.expenseCategoryDao().observeAll()
    suspend fun allExpenseCategories() = db.expenseCategoryDao().getAll()
    suspend fun addExpenseCategory(name: String) = db.expenseCategoryDao().insert(ExpenseCategory(name = name))
    suspend fun deleteExpenseCategory(category: ExpenseCategory) = db.expenseCategoryDao().delete(category)

    // ---- Customers ----
    fun observeCustomers(): Flow<List<Customer>> = db.customerDao().observeAll()
    suspend fun allCustomers() = db.customerDao().getAll()
    suspend fun getCustomer(id: Long) = db.customerDao().getById(id)
    suspend fun saveCustomer(customer: Customer): Long =
        if (customer.id == 0L) db.customerDao().insert(customer) else {
            db.customerDao().update(customer); customer.id
        }
    suspend fun deleteCustomer(customer: Customer) = db.customerDao().delete(customer)
    suspend fun salesForCustomer(customerId: Long) =
        db.saleDao().getAll().filter { it.customerId == customerId }

    // ---- Held orders (park / resume a cart mid-sale) ----
    fun observeHeldOrders(): Flow<List<HeldOrder>> = db.heldOrderDao().observeAll()
    suspend fun holdOrder(order: HeldOrder): Long = db.heldOrderDao().insert(order)
    suspend fun deleteHeldOrder(order: HeldOrder) = db.heldOrderDao().delete(order)

    // ---- Refunds / returns ----
    data class RefundLine(val saleItem: SaleItem, val quantity: Double)

    suspend fun refundItemsForSaleItem(saleItemId: Long) = db.refundItemDao().getForSaleItem(saleItemId)

    /**
     * Refunds some or all of a past sale's line items. Restocks any
     * tracked product by the refunded quantity, records a StockMovement
     * for the audit trail, and bumps [Sale.refundedAmount] so reports and
     * the receipt screen reflect it — the original sale is never edited
     * or deleted.
     */
    suspend fun refundSale(sale: Sale, lines: List<RefundLine>, note: String?): Long {
        val amount = lines.sumOf { it.quantity * it.saleItem.unitPrice }
        val refund = Refund(saleId = sale.id, amount = amount, note = note, createdAt = System.currentTimeMillis())
        val refundId = db.refundDao().insert(refund)

        for (line in lines) {
            val item = line.saleItem
            db.refundItemDao().insert(
                RefundItem(
                    refundId = refundId,
                    saleItemId = item.id,
                    productId = item.productId,
                    productName = item.productName,
                    quantity = line.quantity,
                    amount = line.quantity * item.unitPrice
                )
            )
            val productId = item.productId
            if (productId != null) {
                val product = db.productDao().getById(productId)
                if (product != null && product.trackStock) {
                    db.productDao().adjustStock(productId, line.quantity)
                    db.stockMovementDao().insert(
                        StockMovement(
                            productId = productId,
                            productName = product.name,
                            changeQty = line.quantity,
                            reason = "Return",
                            note = "Refund of ${sale.invoiceNo}",
                            createdAt = refund.createdAt
                        )
                    )
                }
            }
        }

        db.saleDao().update(sale.copy(refundedAmount = sale.refundedAmount + amount))
        return refundId
    }

    // ---- Staff (local PIN accounts only — never an internet login) ----
    fun observeStaff(): Flow<List<StaffUser>> = db.staffUserDao().observeAll()
    suspend fun allStaff() = db.staffUserDao().getAll()
    suspend fun staffByPin(pin: String) = db.staffUserDao().getByPin(pin)
    suspend fun saveStaff(staff: StaffUser): Long =
        if (staff.id == 0L) db.staffUserDao().insert(staff) else {
            db.staffUserDao().update(staff); staff.id
        }
    suspend fun deleteStaff(staff: StaffUser) = db.staffUserDao().delete(staff)

    // ---- Quotations (price checks that never touch stock or reports) ----
    fun observeQuotations(): Flow<List<Quotation>> = db.quotationDao().observeAll()
    suspend fun getQuotation(id: Long) = db.quotationDao().getById(id)
    suspend fun saveQuotation(quotation: Quotation): Long = db.quotationDao().insert(quotation)
    suspend fun deleteQuotation(quotation: Quotation) = db.quotationDao().delete(quotation)

    // ---- Payables (money this shop owes someone else, independent of any sale) ----
    fun observePayables(): Flow<List<Payable>> = db.payableDao().observeAll()
    suspend fun savePayable(payable: Payable): Long =
        if (payable.id == 0L) db.payableDao().insert(payable) else {
            db.payableDao().update(payable); payable.id
        }
    suspend fun deletePayable(payable: Payable) = db.payableDao().delete(payable)

    /** Records a payment this shop makes toward a payable, marking it settled once fully paid. */
    suspend fun payTowardPayable(payable: Payable, amount: Double) {
        val remaining = (payable.totalAmount - payable.paidAmount).coerceAtLeast(0.0)
        val applied = amount.coerceIn(0.0, remaining)
        if (applied <= 0.0) return
        val newPaid = payable.paidAmount + applied
        db.payableDao().update(
            payable.copy(paidAmount = newPaid, isSettled = newPaid >= payable.totalAmount - 0.009)
        )
    }

    // ---- Advance orders (customer pays up front for stock that isn't in yet) ----
    fun observeAdvanceOrders(): Flow<List<AdvanceOrder>> = db.advanceOrderDao().observeAll()
    suspend fun saveAdvanceOrder(order: AdvanceOrder): Long =
        if (order.id == 0L) db.advanceOrderDao().insert(order) else {
            db.advanceOrderDao().update(order); order.id
        }
    suspend fun deleteAdvanceOrder(order: AdvanceOrder) = db.advanceOrderDao().delete(order)
    suspend fun updateAdvanceOrderStatus(order: AdvanceOrder, status: String) =
        db.advanceOrderDao().update(order.copy(status = status))

    // ---- Backup / restore (raw access for BackupManager) ----

    /**
     * Restores tables from a backup. Each table whose list is non-null is
     * emptied and refilled from that list; a null list leaves that table
     * exactly as it is, so a backup holding only some parts doesn't wipe
     * the rest.
     *
     * Everything runs in ONE transaction: if any row fails to insert (or a
     * foreign key doesn't line up), the whole restore is rolled back and
     * the shop's current data is left untouched.
     */
    suspend fun replaceTables(
        categories: List<Category>? = null,
        products: List<Product>? = null,
        stockMovements: List<StockMovement>? = null,
        sales: List<Sale>? = null,
        saleItems: List<SaleItem>? = null,
        refunds: List<Refund>? = null,
        refundItems: List<RefundItem>? = null,
        duePayments: List<DuePayment>? = null,
        customers: List<Customer>? = null,
        expenses: List<Expense>? = null,
        expenseCategories: List<ExpenseCategory>? = null,
        heldOrders: List<HeldOrder>? = null,
        quotations: List<Quotation>? = null,
        payables: List<Payable>? = null,
        advanceOrders: List<AdvanceOrder>? = null,
        staff: List<StaffUser>? = null
    ) = db.withTransaction {
        val sql = db.openHelper.writableDatabase
        // Foreign keys are checked once at commit instead of row by row,
        // so the insert order below can't trip them half-way.
        sql.execSQL("PRAGMA defer_foreign_keys = TRUE")

        // Empty children before parents.
        if (refundItems != null) sql.execSQL("DELETE FROM refund_items")
        if (refunds != null) sql.execSQL("DELETE FROM refunds")
        if (duePayments != null) sql.execSQL("DELETE FROM due_payments")
        if (saleItems != null) sql.execSQL("DELETE FROM sale_items")
        if (sales != null) sql.execSQL("DELETE FROM sales")
        if (stockMovements != null) sql.execSQL("DELETE FROM stock_movements")
        if (products != null) sql.execSQL("DELETE FROM products")
        if (categories != null) sql.execSQL("DELETE FROM categories")
        if (customers != null) sql.execSQL("DELETE FROM customers")
        if (expenses != null) sql.execSQL("DELETE FROM expenses")
        if (expenseCategories != null) sql.execSQL("DELETE FROM expense_categories")
        if (heldOrders != null) sql.execSQL("DELETE FROM held_orders")
        if (quotations != null) sql.execSQL("DELETE FROM quotations")
        if (payables != null) sql.execSQL("DELETE FROM payables")
        if (advanceOrders != null) sql.execSQL("DELETE FROM advance_orders")
        if (staff != null) sql.execSQL("DELETE FROM staff_users")

        // Inserted with their original (nonzero) ids preserved, so that
        // products.categoryId / saleItems.saleId foreign keys still line up.
        categories?.let { db.categoryDao().insertAll(it) }
        products?.let { db.productDao().insertAll(it) }
        stockMovements?.let { db.stockMovementDao().insertAll(it) }
        sales?.let { db.saleDao().insertAll(it) }
        saleItems?.let { db.saleItemDao().insertAll(it) }
        refunds?.let { db.refundDao().insertAll(it) }
        refundItems?.let { db.refundItemDao().insertAll(it) }
        duePayments?.let { db.duePaymentDao().insertAll(it) }
        customers?.let { db.customerDao().insertAll(it) }
        expenses?.let { db.expenseDao().insertAll(it) }
        expenseCategories?.let { db.expenseCategoryDao().insertAll(it) }
        heldOrders?.let { db.heldOrderDao().insertAll(it) }
        quotations?.let { db.quotationDao().insertAll(it) }
        payables?.let { db.payableDao().insertAll(it) }
        advanceOrders?.let { db.advanceOrderDao().insertAll(it) }
        staff?.let { db.staffUserDao().insertAll(it) }
        Unit
    }

    fun rawDb(): AppDatabase = db
}
