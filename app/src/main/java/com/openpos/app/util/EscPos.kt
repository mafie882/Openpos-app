package com.openpos.app.util

import com.openpos.app.data.ChargeCodec
import com.openpos.app.data.entity.Sale
import com.openpos.app.data.entity.SaleItem
import java.io.ByteArrayOutputStream

/**
 * Builds a plain ESC/POS byte stream for a 58mm/80mm thermal receipt
 * printer. No vendor SDK, no network — just the standard escape codes
 * almost every cheap Bluetooth receipt printer understands.
 */
object EscPos {
    private const val ESC = 0x1B
    private const val GS = 0x1D

    /** Characters per line at normal font size — the standard figures for each common paper width. */
    fun lineWidthFor(paperWidthMm: Int): Int = if (paperWidthMm >= 80) 48 else 32

    private fun ByteArrayOutputStream.text(s: String) {
        write(s.toByteArray(Charsets.UTF_8))
    }

    private fun ByteArrayOutputStream.line(s: String = "") {
        text(s)
        write('\n'.code)
    }

    private fun ByteArrayOutputStream.align(center: Boolean) {
        write(ESC); write('a'.code); write(if (center) 1 else 0)
    }

    private fun ByteArrayOutputStream.bold(on: Boolean) {
        write(ESC); write('E'.code); write(if (on) 1 else 0)
    }

    /** GS ! n — double-height + double-width text when [big] is true, normal size otherwise. */
    private fun ByteArrayOutputStream.bigText(big: Boolean) {
        write(GS); write('!'.code); write(if (big) 0x11 else 0x00)
    }

    private fun ByteArrayOutputStream.feedAndCut() {
        write('\n'.code); write('\n'.code); write('\n'.code)
        write(GS); write('V'.code); write(1) // partial cut; ignored harmlessly if unsupported
    }

    fun buildReceipt(
        storeName: String,
        sale: Sale,
        items: List<SaleItem>,
        businessAddress: String? = null,
        businessPhone: String? = null,
        paperWidthMm: Int = 58,
        footerMessage: String = "Thank you!",
        showStaffName: Boolean = true,
        showAmountInWords: Boolean = true,
        showItemNotes: Boolean = true,
        showCustomerName: Boolean = true,
        showBusinessAddress: Boolean = true,
        showBusinessPhone: Boolean = true,
        fontSize: String = "MEDIUM",
        fieldOrder: List<String> = com.openpos.app.data.SettingsPrefs.defaultBillFieldOrder
    ): ByteArray {
        val lineWidth = lineWidthFor(paperWidthMm)
        val out = ByteArrayOutputStream()
        out.write(ESC); out.write('@'.code) // init

        out.align(true)
        out.bold(true)
        if (fontSize == "LARGE") out.bigText(true)
        out.line(storeName)
        if (fontSize == "LARGE") out.bigText(false)
        out.bold(false)
        if (sale.isVoided) {
            out.bold(true)
            out.line("*** VOID ***")
            out.bold(false)
            sale.voidedAt?.let { out.line("Voided ${DateFmt.full(it)}") }
            if (!sale.voidReason.isNullOrBlank()) out.line("Reason: ${sale.voidReason}")
        }
        out.line(sale.invoiceNo)
        out.line(DateFmt.full(sale.createdAt))
        fieldOrder.forEach { key ->
            when (key) {
                "ADDRESS" -> if (showBusinessAddress && !businessAddress.isNullOrBlank()) out.line(businessAddress)
                "PHONE" -> if (showBusinessPhone && !businessPhone.isNullOrBlank()) out.line(businessPhone)
                "CUSTOMER" -> if (showCustomerName && !sale.customerName.isNullOrBlank()) out.line("Customer: ${sale.customerName}")
                "STAFF" -> if (showStaffName && !sale.staffName.isNullOrBlank()) out.line("Served by: ${sale.staffName}")
            }
        }
        out.align(false)
        out.line("-".repeat(lineWidth))

        items.forEach { item ->
            val lineTotal = item.quantity * item.unitPrice - item.lineDiscount
            out.line(item.productName)
            val left = "  ${item.quantity.trimZeros()}${item.unit} x ${Money.format(item.unitPrice)}"
            out.line(left + padStart(Money.format(lineTotal), (lineWidth - left.length).coerceAtLeast(0)))
            if (showItemNotes && !item.note.isNullOrBlank()) {
                out.line("  ${item.note}")
            }
        }

        out.line("-".repeat(lineWidth))
        out.line(totalRow("Subtotal", Money.format(sale.subTotal), lineWidth))
        if (sale.discountAmount > 0) out.line(totalRow("Discount", "-" + Money.format(sale.discountAmount), lineWidth))
        out.line(totalRow("Tax", Money.format(sale.taxAmount), lineWidth))
        ChargeCodec.decode(sale.extraChargesJson).forEach { charge ->
            out.line(totalRow(charge.label, Money.format(charge.amount), lineWidth))
        }
        if (sale.roundOffAdjustment != 0.0) {
            out.line(totalRow("Round off", (if (sale.roundOffAdjustment > 0) "+" else "") + Money.format(sale.roundOffAdjustment), lineWidth))
        }
        out.bold(true)
        out.line(totalRow("TOTAL", Money.format(sale.total), lineWidth))
        out.bold(false)
        if (showAmountInWords) out.line("(${NumberToWords.amountInWords(sale.total)})")
        val methodLabel = if (!sale.bankName.isNullOrBlank()) "${sale.paymentMethod}(${sale.bankName})" else sale.paymentMethod
        out.line(totalRow("Paid ($methodLabel)", Money.format(sale.amountPaid), lineWidth))
        if (sale.changeDue > 0) out.line(totalRow("Change", Money.format(sale.changeDue), lineWidth))
        if (sale.refundedAmount > 0) out.line(totalRow("Refunded", "-" + Money.format(sale.refundedAmount), lineWidth))
        if (sale.isVoided) {
            out.bold(true)
            out.line("*** VOID ***")
            out.bold(false)
        } else if (!sale.isPaid) {
            out.bold(true)
            out.line(totalRow("DUE", Money.format(sale.dueAmount), lineWidth))
            out.bold(false)
        } else {
            out.line("** PAID IN FULL **")
        }

        out.align(true)
        out.line()
        out.line(footerMessage)
        out.feedAndCut()
        return out.toByteArray()
    }

    private fun totalRow(label: String, value: String, lineWidth: Int): String =
        label + padStart(value, (lineWidth - label.length).coerceAtLeast(0))

    private fun padStart(value: String, totalPad: Int): String {
        val pad = totalPad - value.length
        return if (pad > 0) " ".repeat(pad) + value else value
    }
}
