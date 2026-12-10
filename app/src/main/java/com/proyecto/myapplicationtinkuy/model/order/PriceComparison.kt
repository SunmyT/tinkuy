package com.proyecto.myapplicationtinkuy.model.order

import java.math.BigDecimal
import java.math.RoundingMode

internal data class PriceComparison(
    val originalSubtotalCents: Long,
    val agreedSubtotalCents: Long
) {
    val differenceCents: Long get() = originalSubtotalCents - agreedSubtotalCents
    val percentage: String get() {
        val value = BigDecimal.valueOf(kotlin.math.abs(differenceCents)).movePointRight(2)
            .divide(BigDecimal.valueOf(originalSubtotalCents), 2, RoundingMode.HALF_UP)
        return if (differenceCents != 0L && value.signum() == 0) "<0.01%"
        else "${value.stripTrailingZeros().toPlainString()}%"
    }
}

internal fun comparePrices(original: Long?, agreed: Long, quantity: Int): PriceComparison? {
    if (original == null || original <= 0 || agreed <= 0 || quantity <= 0) return null
    return try {
        PriceComparison(Math.multiplyExact(original, quantity.toLong()), Math.multiplyExact(agreed, quantity.toLong()))
    } catch (_: ArithmeticException) {
        null
    }
}
