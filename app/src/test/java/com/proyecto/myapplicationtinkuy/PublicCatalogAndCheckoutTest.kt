package com.proyecto.myapplicationtinkuy

import com.proyecto.myapplicationtinkuy.data.mapper.toCatalogProduct
import com.proyecto.myapplicationtinkuy.data.local.entity.ProductEntity
import com.proyecto.myapplicationtinkuy.data.repository.planCartCheckout
import com.proyecto.myapplicationtinkuy.model.cart.CartItem
import org.junit.Assert.assertEquals
import org.junit.Test

class PublicCatalogAndCheckoutTest {
    @Test
    // Comprueba que el perfil público muestre solo productos activos del UID consultado.
    fun publicCatalogUsesExactOwnerAndActiveProducts() {
        val selected = product("Alpaca", "quilla").toCatalogProduct()
        val sibling = selected.copy(id = "sibling")
        val differentOwner = selected.copy(id = "foreign", ownerId = "different")
        val inactive = selected.copy(id = "inactive", isActive = false)
        assertEquals(listOf(selected, sibling),
            publicProducerProducts(selected.ownerId, listOf(selected, sibling, differentOwner, inactive)))
    }

    @Test
    // Comprueba que un perfil sin propietario identificado no muestre productos ajenos.
    fun catalogWithoutVerifiedOwnerHasNoProducts() {
        val legacy = product("Alpaca", "unassigned").toCatalogProduct()
        assertEquals(emptyList<Any>(), publicProducerProducts(legacy.ownerId, listOf(legacy)))
    }

    @Test
    // Comprueba que se separen las compras por productor y se conserve el grupo inválido.
    fun checkoutPlansIndependentProducersAndBlocksTheWholeInvalidGroup() {
        val products = listOf(
            product("Alpaca", "ale", 8000),
            product("Ceramic", "ale", 9000),
            product("Coffee", "carrasco")
        ).associateBy { it.id }
        val items = products.values.map { CartItem("cart-" + it.id, "buyer", it.id, 1, 0, it.priceCents) }
        val stock = products.keys.associateWith { 3 }
        val (eligible, blocked) = planCartCheckout(items, products, stock, emptySet())
        assertEquals(0, blocked)
        assertEquals(products.keys, eligible)
        assertEquals(17000L, items.filter { products.getValue(it.productId).ownerId == "ale" }
            .sumOf { it.unitPriceCents * it.quantity })
        assertEquals(setOf("Coffee") to 1,
            planCartCheckout(items, products, stock + ("Ceramic" to 0), emptySet()))
        assertEquals(setOf("Coffee") to 1,
            planCartCheckout(items, products, stock, setOf("cart-Alpaca")))
    }
    // Construye un producto de prueba con los datos que necesita el caso.
    private fun product(id: String, ownerId: String, price: Long = 1000) = ProductEntity(
        id, ownerId, "textiles", id, "", price, 3, "unidad", "", true, "", ""
    )
}
