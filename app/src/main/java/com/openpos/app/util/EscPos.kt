package com.openpos.app.util

import com.openpos.app.data.ChargeCodec
import com.openpos.app.data.entity.DuePayment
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
        fieldOrder: List<String> = com.openpos.app.data.SettingsPrefs.defaultBillFieldOrder,
        /** Payments received later against this bill, oldest first (see DuePayment). */
        duePayments: List<DuePayment> = emptyList()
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
        if (duePayments.isEmpty()) {
            out.line(totalRow("Paid ($methodLabel)", Money.format(sale.amountPaid), lineWidth))
        } else {
            val paidAtSale = (sale.amountPaid - duePayments.sumOf { it.amount }).coerceAtLeast(0.0)
            out.line(totalRow("Paid at sale ($methodLabel)", Money.format(paidAtSale), lineWidth))
            out.line("Due payments received:")
            duePayments.forEach { p ->
                out.line(totalRow("  ${DateFmt.day(p.createdAt)}", Money.format(p.amount), lineWidth))
                out.line("    ${paymentLabel(p.paymentMethod, p.bankName)}" + (p.receiptNo?.let { " $it" } ?: ""))
            }
            out.line(totalRow("Total paid", Money.format(sale.amountPaid), lineWidth))
        }
        if (sale.changeDue > 0) out.line(totalRow("Change", Money.format(sale.changeDue), lineWidth))
        if (sale.refundedAmount > 0) out.line(totalRow("Refunded", "-" + Money.format(sale.refundedAmount), lineWidth))
        if (!sale.isPaid) {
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

    /** A money receipt (advance deposit, due payment) — see [MoneyReceipt]. */
    fun buildMoneyReceipt(
        storeName: String,
        receipt: MoneyReceipt,
        businessAddress: String? = null,
        businessPhone: String? = null,
        paperWidthMm: Int = 58,
        footerMessage: String = "Thank you!",
        showStaffName: Boolean = true,
        showAmountInWords: Boolean = true,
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
        fieldOrder.forEach { key ->
            when (key) {
                "ADDRESS" -> if (showBusinessAddress && !businessAddress.isNullOrBlank()) out.line(businessAddress)
                "PHONE" -> if (showBusinessPhone && !businessPhone.isNullOrBlank()) out.line(businessPhone)
            }
        }
        out.line()
        out.bold(true)
        out.line(receipt.title)
        out.bold(false)
        out.line(receipt.number)
        out.line(DateFmt.full(receipt.createdAt))
        out.align(false)
        fieldOrder.forEach { key ->
            when (key) {
                "CUSTOMER" -> if (showCustomerName && !receipt.customerName.isNullOrBlank()) out.line("Customer: ${receipt.customerName}")
                "STAFF" -> if (showStaffName && !receipt.staffName.isNullOrBlank()) out.line("Received by: ${receipt.staffName}")
            }
        }
        receipt.details.forEach { (label, value) -> out.line("$label: $value") }
        out.line("-".repeat(lineWidth))
        receipt.lines.forEach { line ->
            if (line.bold) out.bold(true)
            out.line(totalRow(line.label, Money.format(line.amount), lineWidth))
            if (line.bold) out.bold(false)
        }
        out.line("-".repeat(lineWidth))
        if (showAmountInWords) out.line("(${NumberToWords.amountInWords(receipt.amountReceived)})")
        receipt.status?.let {
            out.bold(true)
            out.line(if (receipt.statusIsDue) it else "** $it **")
            out.bold(false)
        }
        if (!receipt.note.isNullOrBlank()) out.line("Note: ${receipt.note}")

        out.line()
        out.line()
        out.line("Received by: " + "_".repeat((lineWidth - 13).coerceAtLeast(4)))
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
