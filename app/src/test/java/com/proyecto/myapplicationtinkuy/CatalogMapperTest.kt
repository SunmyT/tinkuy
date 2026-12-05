package com.proyecto.myapplicationtinkuy

import com.proyecto.myapplicationtinkuy.data.local.entity.ProductEntity
import com.proyecto.myapplicationtinkuy.data.mapper.toCatalogProduct
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CatalogMapperTest {
    private val entity = ProductEntity(
        id = "Alpaca", ownerId = "unassigned", categoryId = "textiles", name = "Tejido de Alpaca",
        description = "Prenda", priceCents = 8_500L, stock = 20, unit = "unidad", imagePath = "Alpaca",
        isActive = true, producer = "Tejidos Killa", region = "Cusco"
    )

    @Test
    fun productEntityBecomesABusinessModelWithPriceInCents() {
        val product = entity.toCatalogProduct()
        assertEquals("Alpaca", product.id)
        assertEquals("Tejido de Alpaca", product.name)
        assertEquals(8_500L, product.priceCents)
        assertEquals("textiles", product.categoryId)
        assertEquals(20, product.stock)
        assertEquals("Alpaca", product.imagePath)
    }

    @Test
    fun aProductWithoutCategoryKeepsANullCategoryId() {
        assertNull(entity.copy(categoryId = null).toCatalogProduct().categoryId)
    }
}
