package com.proyecto.myapplicationtinkuy

import com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct
import com.proyecto.myapplicationtinkuy.model.catalog.visibleFavorites
import org.junit.Assert.assertEquals
import org.junit.Test

class FavoritesTest {
    private fun product(id: String, active: Boolean = true) = CatalogProduct(
        id = id, ownerId = "o", categoryId = null, name = id, description = "", priceCents = 100,
        stock = 1, unit = "unidad", imagePath = id, isActive = active, producer = "", region = ""
    )

    @Test
    fun onlyFavoritedProductsAreShown() {
        val catalog = listOf(product("a"), product("b"), product("c"))
        assertEquals(listOf("a", "c"), catalog.visibleFavorites(setOf("a", "c")).map { it.id })
    }

    @Test
    fun aDeactivatedProductIsHiddenEvenIfItWasFavorited() {
        val catalog = listOf(product("a"), product("b", active = false))
        assertEquals(listOf("a"), catalog.visibleFavorites(setOf("a", "b")).map { it.id })
    }

    @Test
    fun aFavoriteWithoutAProductInTheCatalogIsIgnored() {
        assertEquals(emptyList<CatalogProduct>(), listOf(product("a")).visibleFavorites(setOf("zzz")))
    }
}
