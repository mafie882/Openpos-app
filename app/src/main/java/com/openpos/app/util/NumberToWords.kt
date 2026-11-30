package com.openpos.app.util

import kotlin.math.roundToLong

/**
 * Spells out a money amount in words for printing on a bill — e.g.
 * "One Thousand Two Hundred Fifty Taka and Fifty Paisa Only". Uses the
 * South Asian numbering system (thousand / lakh / crore) rather than
 * million/billion, since that's what matches a hand-written Taka bill.
 */
object NumberToWords {
    private val ones = arrayOf(
        "", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine",
        "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen",
        "Seventeen", "Eighteen", "Nineteen"
    )
    private val tens = arrayOf(
        "", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety"
    )

    private fun twoDigits(n: Int): String = when {
        n < 20 -> ones[n]
        else -> tens[n / 10] + if (n % 10 != 0) " ${ones[n % 10]}" else ""
    }

    private fun threeDigits(n: Int): String {
        val hundred = n / 100
        val rest = n % 100
        return buildString {
            if (hundred > 0) append("${ones[hundred]} Hundred")
            if (rest > 0) {
                if (hundred > 0) append(" ")
                append(twoDigits(rest))
            }
        }
    }

    /** Converts a non-negative whole number using the lakh/crore grouping. */
    private fun wholeNumberInWords(n: Long): String {
        if (n == 0L) return "Zero"
        var remaining = n
        val crore = remaining / 10000000; remaining %= 10000000
        val lakh = remaining / 100000; remaining %= 100000
        val thousand = remaining / 1000; remaining %= 1000
        val hundreds = remaining

        val parts = mutableListOf<String>()
        if (crore > 0) parts += "${threeDigits(crore.toInt())} Crore"
        if (lakh > 0) parts += "${threeDigits(lakh.toInt())} Lakh"
        if (thousand > 0) parts += "${threeDigits(thousand.toInt())} Thousand"
        if (hundreds > 0) parts += threeDigits(hundreds.toInt())
        return parts.joinToString(" ")
    }

    /**
     * @param currencyName major unit name, e.g. "Taka"
     * @param subUnitName minor unit name, e.g. "Paisa"
     */
    fun amountInWords(
        amount: Double,
        currencyName: String = "Taka",
        subUnitName: String = "Paisa"
    ): String {
        val rounded = (amount.coerceAtLeast(0.0) * 100).roundToLong()
        val whole = rounded / 100
        val fraction = (rounded % 100).toInt()

        val wholeWords = "${wholeNumberInWords(whole)} $currencyName"
        return if (fraction > 0) {
            "$wholeWords and ${twoDigits(fraction)} $subUnitName Only"
        } else {
            "$wholeWords Only"
        }
    }
}
