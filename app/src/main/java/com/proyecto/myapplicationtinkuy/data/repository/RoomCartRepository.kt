package com.proyecto.myapplicationtinkuy.data.repository

import androidx.room.withTransaction
import com.proyecto.myapplicationtinkuy.Product
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.local.dao.CartWithItems
import com.proyecto.myapplicationtinkuy.data.local.entity.CartEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.CartItemEntity
import com.proyecto.myapplicationtinkuy.model.cart.CartSnapshot
import com.proyecto.myapplicationtinkuy.model.order.ShopOrder
import com.proyecto.myapplicationtinkuy.model.order.ShopOrderItem
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

internal class RoomCartRepository(private val database: AppDatabase) : CartRepository {
    private val dao = database.cartDao()
    private val orders = RoomOrderRepository(database)

    override fun observeByOwner(ownerId: String): Flow<CartSnapshot> = flow {
        require(ownerId.isNotBlank())
        database.withTransaction { getOrProvision(ownerId) }
        emitAll(dao.observeByOwner(ownerId).filterNotNull().map { it.snapshot() })
    }

    override suspend fun changeQuantity(ownerId: String, product: Product, delta: Int) {
        require(ownerId.isNotBlank())
        database.withTransaction {
            val current = getOrProvision(ownerId)
            val previous = current.items.firstOrNull { it.productId == product.name }?.quantity ?: 0
            val quantity = (previous.toLong() + delta).coerceIn(0L, MAX_LINE_QUANTITY.toLong()).toInt()
            if (quantity == previous) return@withTransaction

            if (quantity == 0) {
                dao.deleteItem(ownerId, product.name)
            } else {
                dao.upsertItem(CartItemEntity(ownerId, product.name, quantity))
            }
            dao.setCheckoutId(ownerId, newCheckoutId())
        }
    }

    override suspend fun checkout(ownerId: String, checkoutId: String): ShopOrder {
        require(ownerId.isNotBlank() && checkoutId.isNotBlank())
        return database.withTransaction {
            orders.findByRequest(ownerId, checkoutId)?.let { return@withTransaction it }
            val current = getOrProvision(ownerId).snapshot()
            if (current.checkoutId != checkoutId || current.items.isEmpty()) throw CartChangedException()

            val order = orders.createPending(ownerId, checkoutId, current.items)
            dao.deleteItems(ownerId)
            dao.setCheckoutId(ownerId, newCheckoutId())
            order
        }
    }

    // Called inside a transaction. The header remains after checkout, so an empty cart stays empty.
    private suspend fun getOrProvision(ownerId: String): CartWithItems {
        dao.findByOwner(ownerId)?.let { return it }
        val cart = CartEntity(ownerId, newCheckoutId())
        val initialItems = listOf(Product.Alpaca, Product.Ceramic).map {
            CartItemEntity(ownerId, it.name, quantity = 1)
        }
        dao.insertCart(cart)
        initialItems.forEach { dao.upsertItem(it) }
        return CartWithItems(cart, initialItems)
    }

    private fun CartWithItems.snapshot(): CartSnapshot {
        val productsById = items.associateBy { it.productId }
        return CartSnapshot(
            cart.checkoutId,
            Product.entries.mapNotNull { product ->
                productsById[product.name]?.let { ShopOrderItem(product, it.quantity) }
            }
        )
    }

    private fun newCheckoutId(): String = "cart:" + UUID.randomUUID()

    private companion object {
        const val MAX_LINE_QUANTITY = 999
    }
}
