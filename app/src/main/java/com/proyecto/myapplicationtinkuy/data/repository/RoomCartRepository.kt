package com.proyecto.myapplicationtinkuy.data.repository

import androidx.room.withTransaction
import com.proyecto.myapplicationtinkuy.Product
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.local.dao.CartWithItems
import com.proyecto.myapplicationtinkuy.data.local.entity.CartEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.CartItemEntity
import com.proyecto.myapplicationtinkuy.model.cart.CartSnapshot
import com.proyecto.myapplicationtinkuy.model.cart.Cart
import com.proyecto.myapplicationtinkuy.model.cart.CartItem
import com.proyecto.myapplicationtinkuy.model.order.ShopOrder
import com.proyecto.myapplicationtinkuy.model.order.ShopOrderItem
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

internal class RoomCartRepository(
    private val database: AppDatabase,
    private val onChange: (String) -> Unit = {},
    private val orders: RoomOrderRepository = RoomOrderRepository(database)
) : CartRepository {
    private val dao = database.cartDao()

    override fun observeByOwner(ownerId: String): Flow<CartSnapshot> = flow {
        require(ownerId.isNotBlank())
        database.withTransaction { getOrProvision(ownerId) }
        emitAll(dao.observeByOwner(ownerId).filterNotNull().map { it.snapshot() })
    }

    override suspend fun changeQuantity(ownerId: String, product: Product, delta: Int) {
        require(ownerId.isNotBlank())
        database.withTransaction {
            val current = getOrProvision(ownerId)
            val existing = current.items.firstOrNull { it.productId == product.name }
            val previous = existing?.takeUnless { it.syncStatus == "PENDING_DELETE" }?.quantity ?: 0
            val quantity = (previous.toLong() + delta).coerceIn(0L, MAX_LINE_QUANTITY.toLong()).toInt()
            if (quantity == previous) return@withTransaction

            val status = when {
                quantity == 0 -> "PENDING_DELETE"
                existing == null || existing.syncStatus == "PENDING_CREATE" -> "PENDING_CREATE"
                else -> "PENDING_UPDATE"
            }
            dao.upsertItem(CartItemEntity(ownerId, product.name, quantity,
                existing?.id ?: UUID.randomUUID().toString(),
                maxOf(System.currentTimeMillis(), (existing?.updatedAt ?: 0) + 1), status))
            dao.setCheckoutId(ownerId, newCheckoutId())
        }
        onChange(ownerId)
    }

    override suspend fun checkout(ownerId: String, checkoutId: String): ShopOrder {
        require(ownerId.isNotBlank() && checkoutId.isNotBlank())
        val saved = database.withTransaction {
            orders.findByRequest(ownerId, checkoutId)?.let { return@withTransaction it }
            val current = getOrProvision(ownerId).snapshot()
            if (current.checkoutId != checkoutId || current.items.isEmpty()) throw CartChangedException()

            val order = orders.createPending(ownerId, checkoutId, current.items)
            dao.markDeleted(ownerId, System.currentTimeMillis())
            dao.setCheckoutId(ownerId, newCheckoutId())
            order
        }
        onChange(ownerId)
        return saved
    }

    // Called inside a transaction. The header remains after checkout, so an empty cart stays empty.
    private suspend fun getOrProvision(ownerId: String): CartWithItems {
        dao.findByOwner(ownerId)?.let { return it }
        val cart = CartEntity(ownerId, newCheckoutId())
        dao.insertCart(cart)
        return CartWithItems(cart, emptyList())
    }

    private suspend fun CartWithItems.snapshot(): CartSnapshot {
        val productsById = items.filter { it.syncStatus != "PENDING_DELETE" }.associateBy { it.productId }
        val lines = Product.entries.mapNotNull { product ->
            val row = productsById[product.name] ?: return@mapNotNull null
            val price = database.productDao().getById(row.productId)?.priceCents ?: product.unitPrice * 100L
            CartItem(row.id, row.ownerId, row.productId, row.quantity, row.updatedAt, price)
        }
        val model = Cart(cart.ownerId, cart.checkoutId, lines)
        return CartSnapshot(model.checkoutId, model.items.map { item ->
            ShopOrderItem(Product.valueOf(item.productId), item.quantity, unitPriceCents = item.unitPriceCents)
        }, model)
    }

    private fun newCheckoutId(): String = "cart:" + UUID.randomUUID()

    private companion object {
        const val MAX_LINE_QUANTITY = 999
    }
}
