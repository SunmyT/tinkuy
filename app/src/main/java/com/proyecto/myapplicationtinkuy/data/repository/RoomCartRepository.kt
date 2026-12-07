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
import kotlinx.coroutines.flow.combine

internal class RoomCartRepository(
    private val database: AppDatabase,
    private val onChange: (String) -> Unit = {},
    private val orders: RoomOrderRepository = RoomOrderRepository(database)
) : CartRepository {
    private val dao = database.cartDao()

    override fun observeByOwner(ownerId: String): Flow<CartSnapshot> = flow {
        require(ownerId.isNotBlank())
        database.withTransaction { getOrProvision(ownerId) }
        emitAll(dao.observeByOwner(ownerId).filterNotNull().combine(database.productDao().observeAll()) { cart, products ->
            cart.snapshot(products.associateBy { it.id })
        })
    }

    override suspend fun changeQuantity(ownerId: String, productId: String, delta: Int) {
        require(ownerId.isNotBlank())
        database.withTransaction {
            if (delta > 0) requireCommercialProduct(database.productDao().getById(productId), ownerId)
            val current = getOrProvision(ownerId)
            val existing = current.items.firstOrNull { it.productId == productId }
            if (existing != null) {
                val order = database.orderDao().findBySource(ownerId, "CART", existing.id)
                require(order == null || order.order.syncStatus == "SYNCED") {
                    "La línea tiene una confirmación pendiente."
                }
            }
            val previous = existing?.takeUnless { it.syncStatus == "PENDING_DELETE" }?.quantity ?: 0
            val quantity = (previous.toLong() + delta).coerceIn(0L, MAX_LINE_QUANTITY.toLong()).toInt()
            if (quantity == previous) return@withTransaction

            val status = when {
                quantity == 0 -> "PENDING_DELETE"
                existing == null || existing.syncStatus == "PENDING_CREATE" -> "PENDING_CREATE"
                else -> "PENDING_UPDATE"
            }
            dao.upsertItem(CartItemEntity(ownerId, productId, quantity,
                existing?.id ?: UUID.randomUUID().toString(),
                maxOf(System.currentTimeMillis(), (existing?.updatedAt ?: 0) + 1), status))
            dao.setCheckoutId(ownerId, newCheckoutId())
        }
        onChange(ownerId)
    }

    override suspend fun checkout(ownerId: String, checkoutId: String): ShopOrder {
        require(ownerId.isNotBlank() && checkoutId.isNotBlank())
        val saved = database.withTransaction {
            val cart = getOrProvision(ownerId)
            val products = cart.items.filter { it.syncStatus != "PENDING_DELETE" }.associate { item ->
                item.productId to requireCommercialProduct(database.productDao().getById(item.productId), ownerId)
            }
            val current = cart.snapshot(products)
            if (current.checkoutId != checkoutId || current.items.isEmpty()) throw CartChangedException()

            val groups = current.items.groupBy { products.getValue(it.productId).ownerId }
            val supported = groups.filterValues { it.size == 1 }
            require(supported.isNotEmpty()) {
                "La confirmación admite una sola línea por productor. El carrito se conserva."
            }
            supported.map { (producer, lines) ->
                val lineId = current.cart?.items?.firstOrNull { it.productId == lines.single().productId }?.id
                check(!lineId.isNullOrBlank())
                orders.create(ownerId, producer,
                    com.proyecto.myapplicationtinkuy.model.order.OrderSourceType.CART, lineId, lines)
            }.first()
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

    private fun CartWithItems.snapshot(products: Map<String, com.proyecto.myapplicationtinkuy.data.local.entity.ProductEntity>): CartSnapshot {
        val lines = items.filter { it.syncStatus != "PENDING_DELETE" }.map { row ->
            val price = products[row.productId]?.priceCents ?: 0
            CartItem(row.id, row.ownerId, row.productId, row.quantity, row.updatedAt, price)
        }
        val model = Cart(cart.ownerId, cart.checkoutId, lines)
        return CartSnapshot(model.checkoutId, model.items.map { item ->
            val product = products[item.productId]
            val legacyPhoto = Product.entries.firstOrNull { it.name == product?.imagePath } ?: Product.Alpaca
            ShopOrderItem(legacyPhoto, item.quantity, productName = product?.name ?: item.productId,
                unitPriceCents = item.unitPriceCents, productId = item.productId)
        }, model)
    }

    private fun newCheckoutId(): String = "cart:" + UUID.randomUUID()

    private companion object {
        const val MAX_LINE_QUANTITY = 999
    }
}
