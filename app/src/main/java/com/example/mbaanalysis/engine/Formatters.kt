package com.example.mbaanalysis.engine

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object Formatters {

    fun formatCurrency(amount: Double, symbol: String = "$", compact: Boolean = false): String {
        val sign = if (amount < 0) "-" else ""
        val absVal = abs(amount)
        if (compact) {
            return when {
                absVal >= 1_000_000_000.0 -> String.format(Locale.US, "%s%s%.2fB", sign, symbol, absVal / 1_000_000_000.0)
                absVal >= 1_000_000.0 -> String.format(Locale.US, "%s%s%.2fM", sign, symbol, absVal / 1_000_000.0)
                absVal >= 10_000.0 -> String.format(Locale.US, "%s%s%.1fK", sign, symbol, absVal / 1_000.0)
                else -> formatPlainCurrency(amount, symbol)
            }
        }
        return formatPlainCurrency(amount, symbol)
    }

    private fun formatPlainCurrency(amount: Double, symbol: String): String {
        val sign = if (amount < 0) "-" else ""
        val absVal = abs(amount)
        val nf = NumberFormat.getNumberInstance(Locale.US).apply {
            maximumFractionDigits = if (absVal >= 100.0) 0 else 2
            minimumFractionDigits = if (absVal >= 100.0) 0 else 2
        }
        return "$sign$symbol${nf.format(absVal)}"
    }

    fun formatPercent(fraction: Double, decimals: Int = 1): String {
        return String.format(Locale.US, "%.${decimals}f%%", fraction * 100.0)
    }

    fun formatCount(count: Int): String {
        return NumberFormat.getIntegerInstance(Locale.US).format(count)
    }

    fun formatDecimal(value: Double, decimals: Int = 3): String {
        return String.format(Locale.US, "%.${decimals}f", value)
    }

    fun roundPercentInt(fraction: Double): Int = (fraction * 100.0).roundToInt()
}
