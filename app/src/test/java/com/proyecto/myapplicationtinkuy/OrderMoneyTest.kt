package com.proyecto.myapplicationtinkuy

import com.proyecto.myapplicationtinkuy.model.order.centsToSoles
import com.proyecto.myapplicationtinkuy.model.order.solesToCents
import org.junit.Assert.assertEquals
import org.junit.Test

class OrderMoneyTest {
    @Test
    fun solesAndCentsRoundTrip() {
        assertEquals(8_500L, solesToCents(85))
        assertEquals(85, centsToSoles(8_500L))
        assertEquals(0L, solesToCents(0))
        for (soles in listOf(0, 1, 69, 120, 99_999)) assertEquals(soles, centsToSoles(solesToCents(soles)))
    }
}
