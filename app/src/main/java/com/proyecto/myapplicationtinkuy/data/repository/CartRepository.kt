package com.proyecto.myapplicationtinkuy.data.repository

import com.proyecto.myapplicationtinkuy.model.cart.CartSnapshot
import com.proyecto.myapplicationtinkuy.model.order.ShopOrder
import kotlinx.coroutines.flow.Flow

internal interface CartRepository {
    fun observeByOwner(ownerId: String): Flow<CartSnapshot>
    suspend fun changeQuantity(ownerId: String, productId: String, delta: Int)
    suspend fun checkout(ownerId: String, checkoutId: String): ShopOrder
}

internal class CartChangedException : IllegalStateException(
    "El carrito cambió. Revisa los productos antes de volver a confirmar."
)
