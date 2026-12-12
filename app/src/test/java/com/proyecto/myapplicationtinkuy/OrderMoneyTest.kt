package com.proyecto.myapplicationtinkuy

import com.proyecto.myapplicationtinkuy.model.order.centsToSoles
import com.proyecto.myapplicationtinkuy.model.order.formatCents
import com.proyecto.myapplicationtinkuy.model.order.formatSolesInput
import com.proyecto.myapplicationtinkuy.model.order.parseSolesToCents
import com.proyecto.myapplicationtinkuy.model.order.solesToCents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OrderMoneyTest {
    @Test
    // Comprueba que el formato en soles conserve los decimales y los importes grandes.
    fun formatPreservesFractionalSolesAndLongAmounts() {
        assertEquals("S/ 25.50", formatCents(2_550L))
        assertEquals("S/ 0.01", formatCents(1L))
        assertEquals("S/ 21474836.48", formatCents(2_147_483_648L))
        assertEquals("S/ -0.01", formatCents(-1L))
    }

    @Test
    // Comprueba que al editar un producto se recupere y convierta su precio sin cambiarlo.
    fun productInputConvertsExactlyAndPreservesTheStoredPriceOnEdit() {
        assertEquals(5_000L, parseSolesToCents("50.00"))
        assertEquals(4_550L, parseSolesToCents("45.50"))
        assertEquals(4_550L, parseSolesToCents(" 45,5 "))
        for (cents in listOf(1L, 4_550L, 5_000L, 214_748_364_799L, Long.MAX_VALUE)) {
            val text = formatSolesInput(cents)
            assertEquals(cents, parseSolesToCents(text))
        }
        assertEquals("45.50", formatSolesInput(4_550L))
    }

    @Test
    // Comprueba que se rechacen importes que no se puedan convertir con exactitud.
    fun rejectsAmountsThatCannotBeConvertedExactly() {
        for (text in listOf("", "45.505", "4,550.00", "1e2", "92233720368547758.08")) {
            assertNull(parseSolesToCents(text))
        }
    }

    @Test
    // Comprueba que pasar de soles a céntimos y volver conserve el importe.
    fun solesAndCentsRoundTrip() {
        assertEquals(8_500L, solesToCents(85))
        assertEquals(85, centsToSoles(8_500L))
        assertEquals(0L, solesToCents(0))
        for (soles in listOf(0, 1, 69, 120, 99_999)) assertEquals(soles, centsToSoles(solesToCents(soles)))
    }
}
