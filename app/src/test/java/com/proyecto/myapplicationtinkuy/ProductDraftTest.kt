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
    // Comprueba que los datos completos del producto pasen la validación.
    fun aCompleteDraftIsValid() = assertNull(valid.validationError())

    @Test
    // Comprueba que el formulario rechace un nombre de producto vacío.
    fun theNameIsRequired() = assertNotNull(valid.copy(name = "  ").validationError())

    @Test
    // Comprueba que solo se acepten precios de producto mayores que cero.
    fun thePriceMustBePositive() {
        assertNotNull(valid.copy(priceCents = 0).validationError())
        assertNotNull(valid.copy(priceCents = -100).validationError())
    }

    @Test
    // Comprueba que se permita stock cero y se rechace el stock negativo.
    fun stockCannotBeNegativeButCanBeZero() {
        assertNotNull(valid.copy(stock = -1).validationError())
        assertNull(valid.copy(stock = 0).validationError())
    }

    @Test
    // Comprueba que la unidad y el propietario del producto sean obligatorios.
    fun theOwnerAndUnitAreRequired() {
        assertEquals("Falta el productor dueño del producto.", valid.copy(ownerId = "").validationError())
        assertNotNull(valid.copy(unit = "").validationError())
    }
}
