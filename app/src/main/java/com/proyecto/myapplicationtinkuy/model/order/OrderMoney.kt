package com.proyecto.myapplicationtinkuy.model.order

import java.math.BigDecimal

private val solesInput = Regex("[0-9]+([.,][0-9]{1,2})?")

internal fun solesToCents(soles: Int): Long = soles * 100L

internal fun centsToSoles(cents: Long): Int = (cents / 100L).toInt()

internal fun formatSolesInput(cents: Long): String = BigDecimal.valueOf(cents, 2).toPlainString()

internal fun formatCents(cents: Long): String = "S/ ${formatSolesInput(cents)}"

internal fun parseSolesToCents(text: String): Long? {
    val input = text.trim()
    if (!solesInput.matches(input)) return null
    return try {
        BigDecimal(input.replace(',', '.')).movePointRight(2).longValueExact()
    } catch (_: ArithmeticException) {
        null
    }
}
