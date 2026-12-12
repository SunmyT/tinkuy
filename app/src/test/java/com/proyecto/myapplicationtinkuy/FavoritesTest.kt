package com.proyecto.myapplicationtinkuy

import com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct
import com.proyecto.myapplicationtinkuy.model.catalog.visibleFavorites
import org.junit.Assert.assertEquals
import org.junit.Test

class FavoritesTest {
    // Construye un producto de prueba con los datos que necesita el caso.
    private fun product(id: String, active: Boolean = true) = CatalogProduct(
        id = id, ownerId = "o", categoryId = null, name = id, description = "", priceCents = 100,
        stock = 1, unit = "unidad", imagePath = id, isActive = active, producer = ""
    )

    @Test
    // Comprueba que la lista solo muestre productos que la cuenta guardó como favoritos.
    fun onlyFavoritedProductsAreShown() {
        val catalog = listOf(product("a"), product("b"), product("c"))
        assertEquals(listOf("a", "c"), catalog.visibleFavorites(setOf("a", "c")).map { it.id })
    }

    @Test
    // Comprueba que un favorito se oculte si el producto deja de estar activo.
    fun aDeactivatedProductIsHiddenEvenIfItWasFavorited() {
        val catalog = listOf(product("a"), product("b", active = false))
        assertEquals(listOf("a"), catalog.visibleFavorites(setOf("a", "b")).map { it.id })
    }

    @Test
    // Comprueba que no se muestre un favorito si el producto ya no figura en el catálogo.
    fun aFavoriteWithoutAProductInTheCatalogIsIgnored() {
        assertEquals(emptyList<CatalogProduct>(), listOf(product("a")).visibleFavorites(setOf("zzz")))
    }
}
