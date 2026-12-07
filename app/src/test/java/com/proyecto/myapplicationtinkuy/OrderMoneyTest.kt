package com.proyecto.myapplicationtinkuy

import com.proyecto.myapplicationtinkuy.model.order.centsToSoles
import com.proyecto.myapplicationtinkuy.model.order.formatCents
import com.proyecto.myapplicationtinkuy.model.order.solesToCents
import org.junit.Assert.assertEquals
import org.junit.Test

class OrderMoneyTest {
    @Test
    fun formatPreservesFractionalSolesAndLongAmounts() {
        assertEquals("S/ 25.50", formatCents(2_550L))
        assertEquals("S/ 0.01", formatCents(1L))
        assertEquals("S/ 21474836.48", formatCents(2_147_483_648L))
    }

    @Test
    fun solesAndCentsRoundTrip() {
        assertEquals(8_500L, solesToCents(85))
        assertEquals(85, centsToSoles(8_500L))
        assertEquals(0L, solesToCents(0))
        for (soles in listOf(0, 1, 69, 120, 99_999)) assertEquals(soles, centsToSoles(solesToCents(soles)))
    }
}
