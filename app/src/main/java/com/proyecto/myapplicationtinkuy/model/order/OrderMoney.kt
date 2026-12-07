package com.proyecto.myapplicationtinkuy.model.order

/** Room guarda el dinero en céntimos (Long); la UI de pedidos todavía muestra soles enteros. */
internal fun solesToCents(soles: Int): Long = soles * 100L

internal fun centsToSoles(cents: Long): Int = (cents / 100L).toInt()

internal fun formatCents(cents: Long): String =
    java.math.BigDecimal.valueOf(cents, 2).toPlainString().let { "S/ $it" }
