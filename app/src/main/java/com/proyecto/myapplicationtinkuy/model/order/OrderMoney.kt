package com.proyecto.myapplicationtinkuy.model.order

import java.math.BigDecimal

private val solesInput = Regex("[0-9]+([.,][0-9]{1,2})?")

// Convierte un importe en soles a su equivalente exacto en céntimos.
internal fun solesToCents(soles: Int): Long = soles * 100L

// Convierte un importe en céntimos a soles.
internal fun centsToSoles(cents: Long): Int = (cents / 100L).toInt()

// Da formato al importe en céntimos para mostrarlo como soles.
internal fun formatSolesInput(cents: Long): String = BigDecimal.valueOf(cents, 2).toPlainString()

// Da formato al importe en céntimos para mostrarlo como soles.
internal fun formatCents(cents: Long): String = "S/ ${formatSolesInput(cents)}"

// Lee el importe escrito en soles y lo convierte a céntimos sin redondear.
internal fun parseSolesToCents(text: String): Long? {
    val input = text.trim()
    if (!solesInput.matches(input)) return null
    return try {
        BigDecimal(input.replace(',', '.')).movePointRight(2).longValueExact()
    } catch (_: ArithmeticException) {
        null
    }
}
