package com.openpos.app.ui.cart

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.openpos.app.data.ChargeCodec
import com.openpos.app.data.ChargeLine
import com.openpos.app.data.ChargeType
import com.openpos.app.data.HeldLineDto
import com.openpos.app.data.HeldOrderCodec
import com.openpos.app.data.ResolvedCharge
import com.openpos.app.data.entity.HeldOrder
import com.openpos.app.data.entity.Product
import com.openpos.app.data.entity.StaffUser
import com.openpos.app.data.permissionSet
import com.openpos.app.data.repository.PosRepository
import kotlinx.coroutines.launch

data class CartLineUi(
    val product: Product?,
    val name: String,
    var quantity: Double,
    val unitPrice: Double,
    val unitCost: Double,
    val taxPercent: Double,
    var lineDiscount: Double = 0.0,
    val unit: String = "pcs",
    var note: String? = null,
    /** Set when this line was sourced from another shop nearby instead of this shop's own stock. */
    var sourcedFromShop: String? = null
) {
    val subtotal get() = quantity * unitPrice
    val tax get() = (subtotal - lineDiscount) * (taxPercent / 100.0)
    val total get() = subtotal - lineDiscount + tax
}

/**
 * Lives at NavGraph scope so Products, Cart and Checkout all share one cart.
 */
class CartViewModel(private val repository: PosRepository) : ViewModel() {

    var lines = mutableStateOf<List<CartLineUi>>(emptyList())
        private set

    var orderDiscount by mutableStateOf(0.0)
    var customerName by mutableStateOf("")
    var customerId by mutableStateOf<Long?>(null)
    var note by mutableStateOf("")
    var lastCompletedSaleId by mutableStateOf<Long?>(null)
    var errorMessage by mutableStateOf<String?>(null)

    // True while the current cart is being built as a price-check
    // quotation rather than a real sale — see saveAsQuotation().
    var isQuotationMode by mutableStateOf(false)

    // Named extra charges — delivery fee, labour, transport, VAT, etc.
    // Each is either a percentage of the goods subtotal or a flat amount.
    var extraCharges by mutableStateOf<List<ChargeLine>>(emptyList())

    /**
     * The difference between the computed total and what the customer is
     * actually being charged — e.g. rounding ৳328 down to ৳325, or
     * accepting a few taka less. Set directly, or via [roundTo].
     */
    var roundOffAdjustment by mutableStateOf(0.0)

    fun addExtraCharge(charge: ChargeLine) {
        extraCharges = extraCharges + charge
    }

    fun removeExtraCharge(index: Int) {
        extraCharges = extraCharges.filterIndexed { i, _ -> i != index }
    }

    /** Rounds the pre-round-off total to the nearest [step] (e.g. 5 or 10) and records the difference. */
    fun roundTo(step: Int) {
        val raw = rawTotal
        val rounded = (Math.round(raw / step) * step).toDouble()
        roundOffAdjustment = rounded - raw
    }

    fun clearRoundOff() {
        roundOffAdjustment = 0.0
    }

    // Local, on-device staff session (optional, off by default — see
    // SettingsPrefs.requireStaffPin). Never an internet account.
    var loggedInStaffId by mutableStateOf<Long?>(null)
    var loggedInStaffName by mutableStateOf<String?>(null)
    var loggedInStaffRole by mutableStateOf<String?>(null)
    var loggedInStaffPermissions by mutableStateOf<Set<String>>(emptySet())
    // createdAt, alongside the id, tells this account apart from a different
    // person who got the same id from a restored backup.
    private var loggedInStaffCreatedAt: Long? = null

    /**
     * Whether the PIN lock is on right now. Kept up to date by the nav graph,
     * which watches the setting, so turning the lock on or off (or a restore
     * changing it) takes effect straight away rather than at the next start.
     */
    var requireStaffPin by mutableStateOf(false)

    fun logInStaff(staff: StaffUser) {
        loggedInStaffId = staff.id
        loggedInStaffName = staff.name
        loggedInStaffRole = staff.role
        loggedInStaffPermissions = staff.permissionSet()
        loggedInStaffCreatedAt = staff.createdAt
    }

    fun logOutStaff() {
        loggedInStaffId = null
        loggedInStaffName = null
        loggedInStaffRole = null
        loggedInStaffPermissions = emptySet()
        loggedInStaffCreatedAt = null
    }

    /**
     * Keeps the logged-in account in step with the staff table: an admin's
     * change to its role or permissions applies at once, and an account that
     * was deleted, switched off, or replaced by a restore is logged out.
     */
    fun syncLoggedInStaff(allStaff: List<StaffUser>) {
        val id = loggedInStaffId ?: return
        val me = allStaff.firstOrNull { it.id == id && it.createdAt == loggedInStaffCreatedAt }
        if (me == null || !me.isActive) {
            logOutStaff()
        } else if (me.name != loggedInStaffName || me.role != loggedInStaffRole ||
            me.permissionSet() != loggedInStaffPermissions
        ) {
            logInStaff(me)
        }
    }

    /** [hasPermission] for the PIN lock's current state. */
    fun can(key: String): Boolean = hasPermission(requireStaffPin, key)

    /**
     * True if there's no reason to restrict [key] right now: no staff PIN
     * is required at all (single-person shop), the logged-in account is an
     * admin, or that specific permission was granted to this cashier.
     */
    fun hasPermission(requireStaffPin: Boolean, key: String): Boolean =
        !requireStaffPin || loggedInStaffRole == "ADMIN" || loggedInStaffPermissions.contains(key)

    val subTotal get() = lines.value.sumOf { it.subtotal }
    val taxTotal get() = lines.value.sumOf { it.tax }
    val extraChargesTotal get() = extraCharges.sumOf { it.resolve(subTotal) }

    /** Total before any manual round-off / "accept a bit less" adjustment. */
    val rawTotal get() = (subTotal - orderDiscount + taxTotal + extraChargesTotal).coerceAtLeast(0.0)
    val grandTotal get() = (rawTotal + roundOffAdjustment).coerceAtLeast(0.0)
    val itemCount get() = lines.value.sumOf { it.quantity }

    fun addProduct(product: Product) {
        val existing = lines.value.toMutableList()
        val idx = existing.indexOfFirst { it.product?.id == product.id }
        if (idx >= 0) {
            val line = existing[idx]
            existing[idx] = line.copy(quantity = line.quantity + 1)
        } else {
            existing.add(
                CartLineUi(
                    product = product,
                    name = product.name,
                    quantity = 1.0,
                    unitPrice = product.sellPrice,
                    unitCost = product.costPrice,
                    taxPercent = product.taxPercent,
                    unit = product.unit
                )
            )
        }
        lines.value = existing
    }

    fun setQuantity(index: Int, quantity: Double) {
        val existing = lines.value.toMutableList()
        if (index in existing.indices) {
            if (quantity <= 0) {
                existing.removeAt(index)
            } else {
                existing[index] = existing[index].copy(quantity = quantity)
            }
            lines.value = existing
        }
    }

    /** A free-text description printed under this line on the receipt (size, spec, custom note, etc). */
    fun setLineNote(index: Int, note: String) {
        val existing = lines.value.toMutableList()
        if (index in existing.indices) {
            existing[index] = existing[index].copy(note = note.ifBlank { null })
            lines.value = existing
        }
    }

    /** Records that this line's stock came from another shop nearby rather than our own, when ours ran out. */
    fun setLineSourcedFrom(index: Int, shopName: String) {
        val existing = lines.value.toMutableList()
        if (index in existing.indices) {
            existing[index] = existing[index].copy(sourcedFromShop = shopName.ifBlank { null })
            lines.value = existing
        }
    }

    fun removeLine(index: Int) {
        val existing = lines.value.toMutableList()
        if (index in existing.indices) {
            existing.removeAt(index)
            lines.value = existing
        }
    }

    fun clearCart() {
        lines.value = emptyList()
        orderDiscount = 0.0
        customerName = ""
        customerId = null
        note = ""
        extraCharges = emptyList()
        roundOffAdjustment = 0.0
        isQuotationMode = false
    }

    /**
     * Saves the current cart as a [com.openpos.app.data.entity.Quotation] —
     * a price check for someone who's just asking, not buying. Never
     * touches stock, payments, or staff attribution. Clears the cart
     * afterwards, same as completing a real sale.
     */
    fun saveAsQuotation(onDone: () -> Unit = {}) {
        if (lines.value.isEmpty()) {
            errorMessage = "Nothing to quote yet — add a product first."
            return
        }
        val dtoLines = lines.value.map {
            HeldLineDto(
                productId = it.product?.id,
                name = it.name,
                quantity = it.quantity,
                unitPrice = it.unitPrice,
                unitCost = it.unitCost,
                taxPercent = it.taxPercent,
                lineDiscount = it.lineDiscount,
                unit = it.unit,
                note = it.note
            )
        }
        viewModelScope.launch {
            val quoteNo = "QUO-" + System.currentTimeMillis().toString().takeLast(8)
            repository.saveQuotation(
                com.openpos.app.data.entity.Quotation(
                    quoteNo = quoteNo,
                    linesJson = HeldOrderCodec.encode(dtoLines),
                    orderDiscount = orderDiscount,
                    customerName = customerName.ifBlank { null },
                    note = note.ifBlank { null },
                    createdAt = System.currentTimeMillis(),
                    extraChargesJson = if (extraCharges.isEmpty()) null else ChargeCodec.encodeLines(extraCharges),
                    customerId = customerId
                )
            )
            clearCart()
            onDone()
        }
    }

    /** Loads a saved quotation back into the active cart so it can be turned into a real sale. */
    fun loadQuotationIntoCart(quotation: com.openpos.app.data.entity.Quotation, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val dtoLines = HeldOrderCodec.decode(quotation.linesJson)
            val restored = dtoLines.map { dto ->
                val product = dto.productId?.let { repository.getProduct(it) }
                CartLineUi(
                    product = product,
                    name = dto.name,
                    quantity = dto.quantity,
                    unitPrice = dto.unitPrice,
                    unitCost = dto.unitCost,
                    taxPercent = dto.taxPercent,
                    lineDiscount = dto.lineDiscount,
                    unit = dto.unit,
                    note = dto.note
                )
            }
            lines.value = restored
            orderDiscount = quotation.orderDiscount
            customerName = quotation.customerName ?: ""
            customerId = quotation.customerId
            note = quotation.note ?: ""
            extraCharges = ChargeCodec.decodeLines(quotation.extraChargesJson)
            roundOffAdjustment = 0.0
            isQuotationMode = false
            onDone()
        }
    }

    /** Snapshots the current cart into [com.openpos.app.data.entity.HeldOrder] and clears it. */
    fun holdCurrentOrder(label: String, onDone: () -> Unit = {}) {
        if (lines.value.isEmpty()) return
        val dtoLines = lines.value.map {
            HeldLineDto(
                productId = it.product?.id,
                name = it.name,
                quantity = it.quantity,
                unitPrice = it.unitPrice,
                unitCost = it.unitCost,
                taxPercent = it.taxPercent,
                lineDiscount = it.lineDiscount,
                unit = it.unit,
                note = it.note
            )
        }
        val order = HeldOrder(
            label = label.ifBlank { "Parked order" },
            linesJson = HeldOrderCodec.encode(dtoLines),
            orderDiscount = orderDiscount,
            customerName = customerName.ifBlank { null },
            note = note.ifBlank { null },
            createdAt = System.currentTimeMillis(),
            extraChargesJson = if (extraCharges.isEmpty()) null else ChargeCodec.encodeLines(extraCharges),
            customerId = customerId
        )
        viewModelScope.launch {
            repository.holdOrder(order)
            clearCart()
            onDone()
        }
    }

    /**
     * Loads a held order back into the active cart (replacing whatever is
     * in it — the caller should confirm with the user first if the cart is
     * not already empty) and removes it from the held list.
     */
    fun resumeHeldOrder(order: HeldOrder, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val dtoLines = HeldOrderCodec.decode(order.linesJson)
            val restored = dtoLines.map { dto ->
                val product = dto.productId?.let { repository.getProduct(it) }
                CartLineUi(
                    product = product,
                    name = dto.name,
                    quantity = dto.quantity,
                    unitPrice = dto.unitPrice,
                    unitCost = dto.unitCost,
                    taxPercent = dto.taxPercent,
                    lineDiscount = dto.lineDiscount,
                    unit = dto.unit,
                    note = dto.note
                )
            }
            lines.value = restored
            orderDiscount = order.orderDiscount
            customerName = order.customerName ?: ""
            customerId = order.customerId
            note = order.note ?: ""
            extraCharges = ChargeCodec.decodeLines(order.extraChargesJson)
            roundOffAdjustment = 0.0
            repository.deleteHeldOrder(order)
            onDone()
        }
    }

    /**
     * @param allowDue when false (the default), paying less than the total
     * is rejected as a mistake. When true (the cashier explicitly marked
     * this sale as "Due / credit"), an underpayment is accepted and the
     * shortfall is recorded as [com.openpos.app.data.entity.Sale.dueAmount].
     */
    fun checkout(
        amountPaid: Double,
        paymentMethod: String,
        allowDue: Boolean = false,
        bankName: String? = null
    ) {
        if (lines.value.isEmpty()) {
            errorMessage = "Cart is empty."
            return
        }
        if (!allowDue && amountPaid < grandTotal) {
            errorMessage = "Amount paid is less than the total due."
            return
        }
        viewModelScope.launch {
            val repoLines = lines.value.map {
                PosRepository.CartLine(
                    product = it.product,
                    name = it.name,
                    quantity = it.quantity,
                    unitPrice = it.unitPrice,
                    unitCost = it.unitCost,
                    taxPercent = it.taxPercent,
                    lineDiscount = it.lineDiscount,
                    unit = it.unit,
                    note = it.note,
                    sourcedFromShop = it.sourcedFromShop
                )
            }
            val resolvedCharges = extraCharges.map { ResolvedCharge(it.label, it.resolve(subTotal)) }
            val saleId = repository.completeSale(
                lines = repoLines,
                discountAmount = orderDiscount,
                amountPaid = amountPaid,
                paymentMethod = paymentMethod,
                customerName = customerName.ifBlank { null },
                note = note.ifBlank { null },
                customerId = customerId,
                staffId = loggedInStaffId,
                staffName = loggedInStaffName,
                extraCharges = resolvedCharges,
                roundOffAdjustment = roundOffAdjustment,
                bankName = bankName?.ifBlank { null }
            )
            lastCompletedSaleId = saleId
            clearCart()
        }
    }
}
