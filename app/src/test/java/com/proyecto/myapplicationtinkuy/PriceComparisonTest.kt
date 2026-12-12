package com.proyecto.myapplicationtinkuy

import com.proyecto.myapplicationtinkuy.model.order.comparePrices
import com.proyecto.myapplicationtinkuy.model.order.formatCents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PriceComparisonTest {
    @Test
    // Comprueba el ahorro exacto al comprar una o varias unidades.
    fun showsExactSavingsForOneAndMultipleUnits() {
        val single = checkNotNull(comparePrices(5000, 4500, 1))
        assertEquals("10%", single.percentage)
        assertEquals("S/ 5.00", formatCents(single.differenceCents))
        val multiple = checkNotNull(comparePrices(5000, 4500, 3))
        assertEquals("10%", multiple.percentage)
        assertEquals(15000L, multiple.originalSubtotalCents)
        assertEquals(13500L, multiple.agreedSubtotalCents)
        assertEquals(1500L, multiple.differenceCents)
    }

    @Test
    // Comprueba que precios iguales o mayores al original no se muestren como ahorro.
    fun equalAndHigherPricesAreNotSavings() {
        assertEquals(0L, checkNotNull(comparePrices(5000, 5000, 1)).differenceCents)
        val increase = checkNotNull(comparePrices(5000, 5500, 2))
        assertEquals(-1000L, increase.differenceCents)
        assertEquals("10%", increase.percentage)
    }

    @Test
    // Comprueba que no se invente un ahorro si faltan importes o el cálculo excede el rango.
    fun missingSnapshotsAndOverflowDoNotProduceSavings() {
        assertNull(comparePrices(null, 4500, 1))
        assertNull(comparePrices(Long.MAX_VALUE, 4500, 2))
    }
}
