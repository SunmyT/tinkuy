package com.proyecto.myapplicationtinkuy.data.repository

import com.proyecto.myapplicationtinkuy.model.cart.CartSnapshot
import com.proyecto.myapplicationtinkuy.model.order.ShopOrder
import kotlinx.coroutines.flow.Flow

internal interface CartRepository {
    // Observa los registros que pertenecen a la cuenta indicada.
    fun observeByOwner(ownerId: String): Flow<CartSnapshot>
    // Ajusta la cantidad de un producto sin superar las unidades disponibles.
    suspend fun changeQuantity(ownerId: String, productId: String, delta: Int)
    // Solicita la compra de los grupos válidos y conserva las líneas pendientes o rechazadas.
    suspend fun checkout(ownerId: String, checkoutId: String): ShopOrder
}

internal class CartChangedException : IllegalStateException(
    "El carrito cambió. Revisa los productos antes de volver a confirmar."
)
