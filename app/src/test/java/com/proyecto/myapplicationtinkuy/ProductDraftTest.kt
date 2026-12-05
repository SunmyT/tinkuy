package com.proyecto.myapplicationtinkuy

import com.proyecto.myapplicationtinkuy.model.catalog.ProductDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ProductDraftTest {
    private val valid = ProductDraft(
        ownerId = "owner-1", categoryId = "textiles", name = "Chullo", description = "Tejido a mano",
        priceCents = 4500, stock = 3, unit = "unidad"
    )

    @Test
    fun aCompleteDraftIsValid() = assertNull(valid.validationError())

    @Test
    fun theNameIsRequired() = assertNotNull(valid.copy(name = "  ").validationError())

    @Test
    fun thePriceMustBePositive() {
        assertNotNull(valid.copy(priceCents = 0).validationError())
        assertNotNull(valid.copy(priceCents = -100).validationError())
    }

    @Test
    fun stockCannotBeNegativeButCanBeZero() {
        assertNotNull(valid.copy(stock = -1).validationError())
        assertNull(valid.copy(stock = 0).validationError())
    }

    @Test
    fun theOwnerAndUnitAreRequired() {
        assertEquals("Falta el productor dueño del producto.", valid.copy(ownerId = "").validationError())
        assertNotNull(valid.copy(unit = "").validationError())
    }
}
