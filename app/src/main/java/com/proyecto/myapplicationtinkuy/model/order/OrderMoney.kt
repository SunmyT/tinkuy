package com.proyecto.myapplicationtinkuy.model.order

/** Room guarda el dinero en céntimos (Long); la UI de pedidos todavía muestra soles enteros. */
internal fun solesToCents(soles: Int): Long = soles * 100L

internal fun centsToSoles(cents: Long): Int = (cents / 100L).toInt()
