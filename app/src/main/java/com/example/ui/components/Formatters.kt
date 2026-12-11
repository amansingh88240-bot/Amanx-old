package com.example.ui.components

import com.example.model.ContractSpec
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object Formatters {
    private val usdtFormat = DecimalFormat("#,##0.00")
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val dateTimeFormat = SimpleDateFormat("MM/dd HH:mm:ss", Locale.US)

    fun formatPrice(price: Double, decimals: Int): String {
        val pattern = if (decimals <= 0) "#,##0" else "#,##0.${"0".repeat(decimals)}"
        return DecimalFormat(pattern).format(price)
    }

    fun formatPrice(price: Double, spec: ContractSpec): String = formatPrice(price, spec.priceDecimals)

    fun formatQty(qty: Double, decimals: Int): String {
        val pattern = if (decimals <= 0) "#,##0" else "#,##0.${"0".repeat(decimals)}"
        return DecimalFormat(pattern).format(qty)
    }

    fun formatUsdt(amount: Double, showSign: Boolean = false): String {
        val formatted = usdtFormat.format(abs(amount))
        return when {
            amount < 0.0 -> "-$$formatted"
            showSign && amount > 0.0 -> "+$$formatted"
            else -> "$$formatted"
        }
    }

    fun formatCompactUsdt(amount: Double): String {
        val absVal = abs(amount)
        val prefix = if (amount < 0.0) "-$" else "$"
        return when {
            absVal >= 1_000_000_000.0 -> "$prefix${"%.2f".format(absVal / 1_000_000_000.0)}B"
            absVal >= 1_000_000.0 -> "$prefix${"%.2f".format(absVal / 1_000_000.0)}M"
            absVal >= 1_000.0 -> "$prefix${"%.2f".format(absVal / 1_000.0)}K"
            else -> "$prefix${"%.2f".format(absVal)}"
        }
    }

    fun formatPercent(pct: Double, showSign: Boolean = true): String {
        val sign = when {
            pct > 0.0 && showSign -> "+"
            pct < 0.0 -> "-"
            else -> ""
        }
        return "$sign${"%.2f".format(abs(pct))}%"
    }

    fun formatFundingRate(rate: Double): String {
        val pct = rate * 100.0
        val sign = if (pct >= 0.0) "+" else "-"
        return "$sign${"%.4f".format(abs(pct))}%"
    }

    fun formatCountdown(seconds: Long): String {
        val s = seconds.coerceAtLeast(0L)
        val hrs = s / 3600L
        val mins = (s % 3600L) / 60L
        val secs = s % 60L
        return "%02d:%02d:%02d".format(hrs, mins, secs)
    }

    fun formatTime(ms: Long): String = timeFormat.format(Date(ms))

    fun formatDateTime(ms: Long): String = dateTimeFormat.format(Date(ms))
}
