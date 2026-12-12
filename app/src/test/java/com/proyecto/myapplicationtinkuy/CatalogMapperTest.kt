package com.proyecto.myapplicationtinkuy

import com.proyecto.myapplicationtinkuy.data.local.entity.ProductEntity
import com.proyecto.myapplicationtinkuy.data.mapper.toCatalogProduct
import com.proyecto.myapplicationtinkuy.data.remote.PublicProducer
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
    // Comprueba que el mapeo del producto conserve el precio en céntimos y sus datos de catálogo.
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
    // Comprueba que un producto sin categoría pueda convertirse conservando ese dato vacío.
    fun aProductWithoutCategoryKeepsANullCategoryId() {
        assertNull(entity.copy(categoryId = null).toCatalogProduct().categoryId)
    }

    @Test
    // Comprueba que los destacados se ordenen por ventas y respeten stock, categoría y límite de cuatro.
    fun featuredProductsAreAvailableDistinctAndLimitedAfterFilteringByCategory() {
        val sample = entity.toCatalogProduct()
        val eligible = (1..5).map { sample.copy(id = "t$it", name = "Tejido $it") }
        val items = eligible.reversed() + listOf(
            eligible.first(), sample.copy(id = "no-stock", name = "A", stock = 0),
            sample.copy(id = "inactive", name = "B", isActive = false),
            sample.copy(id = "ceramic", name = "Cerámica", categoryId = "ceramics")
        )
        assertEquals(eligible.take(4), Category.Textiles.featured(items))
        assertEquals(listOf("ceramic", "t1", "t2", "t3"), Category.All.featured(items).map { it.id })
        val units = mapOf("t4" to 6L, "t5" to 9L, "ceramic" to 11L, "inactive" to 50L, "no-stock" to 25L)
        assertEquals(listOf("ceramic", "t5", "t4", "t1"), Category.All.featured(items, units).map { it.id })
        assertEquals(listOf("t5", "t4", "t1", "t2"), Category.Textiles.featured(items, units).map { it.id })
    }

    @Test
    // Comprueba que la búsqueda use la ubicación pública del productor y no el campo antiguo del producto.
    fun locationSearchUsesTheProducerProfileAndIgnoresTheLegacyRoomRegion() {
        val product = entity.toCatalogProduct()
        assertEquals(emptyList<Any>(), Category.All.filter(listOf(product), "cusco"))

        val producer = PublicProducer("Tejidos Killa", null, "Jesús María", "Lima", "Lima")
        val located = product.copy(producerLocation = producer.location)
        assertEquals("Jesús María, Lima", producer.location)
        assertEquals(listOf(located), Category.All.filter(listOf(located), "alpaca jesus maria"))
    }
}
