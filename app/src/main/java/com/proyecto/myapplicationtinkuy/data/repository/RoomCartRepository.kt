package com.proyecto.myapplicationtinkuy.data.repository

import androidx.room.withTransaction
import com.proyecto.myapplicationtinkuy.Product
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.local.dao.CartWithItems
import com.proyecto.myapplicationtinkuy.data.local.entity.CartEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.CartItemEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.ProductEntity
import com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct
import com.proyecto.myapplicationtinkuy.model.cart.CartSnapshot
import com.proyecto.myapplicationtinkuy.model.cart.Cart
import com.proyecto.myapplicationtinkuy.model.cart.CartItem
import com.proyecto.myapplicationtinkuy.model.order.ShopOrder
import com.proyecto.myapplicationtinkuy.model.order.ShopOrderItem
import com.proyecto.myapplicationtinkuy.model.order.OrderSourceType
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
    private val orderDao = database.orderDao()

    override fun observeByOwner(ownerId: String): Flow<CartSnapshot> = flow {
        require(ownerId.isNotBlank())
        database.withTransaction { getOrProvision(ownerId) }
        emitAll(combine(dao.observeByOwner(ownerId).filterNotNull(), database.productDao().observeAll(),
            orderDao.observePendingCartSources(ownerId)) { cart, products, pending ->
            cart.snapshot(products.associateBy { it.id }, pending.toSet())
        })
    }

    override suspend fun changeQuantity(ownerId: String, productId: String, delta: Int) {
        require(ownerId.isNotBlank())
        database.withTransaction {
            val current = getOrProvision(ownerId)
            val existing = current.items.firstOrNull { it.productId == productId }
            if (existing != null) {
                val order = orderDao.findBySource(ownerId, "CART", existing.id)
                require(order == null) {
                    "La línea tiene una confirmación pendiente."
                }
            }
            val previous = existing?.takeUnless { it.syncStatus == "PENDING_DELETE" }?.quantity ?: 0
            val proposed = (previous.toLong() + delta).coerceAtLeast(0)
            if (delta > 0) {
                val product = requireCommercialProduct(database.productDao().getById(productId), ownerId)
                val limit = availableForCart(product, ownerId)
                require(proposed <= limit) { "Stock disponible: $limit." }
            }
            val quantity = proposed.toInt()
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
            dao.setCheckoutError(ownerId, null)
        }
        onChange(ownerId)
    }

    override suspend fun checkout(ownerId: String, checkoutId: String): ShopOrder {
        require(ownerId.isNotBlank() && checkoutId.isNotBlank())
        val saved = database.withTransaction {
            val cart = getOrProvision(ownerId)
            val lines = cart.items.filter { it.syncStatus != "PENDING_DELETE" }
            val products = lines.mapNotNull { database.productDao().getById(it.productId) }.associateBy { it.id }
            val existing = lines.mapNotNull { line -> orderDao.findBySource(ownerId, "CART", line.id) }
            val current = cart.snapshot(products, existing.map { it.order.sourceId }.toSet())
            if (current.checkoutId != checkoutId || current.items.isEmpty()) throw CartChangedException()

            if (current.checkoutProducts.isEmpty()) {
                val pending = existing.firstOrNull { it.order.syncStatus == "PENDING_CREATE" }
                require(pending != null) { "No hay líneas disponibles para confirmar. Revisa el stock y los grupos del carrito." }
                return@withTransaction orders.findBySource(ownerId, OrderSourceType.CART, pending.order.sourceId)
                    ?: error("La solicitud cambió durante la confirmación.")
            }
            dao.setCheckoutError(ownerId, null)
            current.items.filter { it.productId in current.checkoutProducts }.map { item ->
                val lineId = lines.first { it.productId == item.productId }.id
                orders.create(ownerId, products.getValue(item.productId).ownerId, OrderSourceType.CART, lineId, listOf(item))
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

    private fun CartWithItems.snapshot(products: Map<String, ProductEntity>, pendingSources: Set<String>): CartSnapshot {
        val visibleItems = items.filter { row ->
            row.syncStatus != "PENDING_DELETE" && !(com.proyecto.myapplicationtinkuy.BuildConfig.COMMERCIAL_SYNC_ENABLED &&
                products[row.productId]?.let { product ->
                    product.ownerId == "unassigned" && Product.entries.any { it.name == product.id }
                } == true)
        }
        val lines = visibleItems.map { row ->
            val price = products[row.productId]?.priceCents ?: 0
            CartItem(row.id, row.ownerId, row.productId, row.quantity, row.updatedAt, price)
        }
        val model = Cart(cart.ownerId, cart.checkoutId, lines)
        val available = model.items.associate { it.productId to availableForCart(products[it.productId], cart.ownerId) }
        val rejected = items.filter { it.checkoutRejection != null }
        val (eligible, blockedGroups) = planCartCheckout(model.items, products, available,
            pendingSources + rejected.map { it.id })
        return CartSnapshot(model.checkoutId, model.items.map { item ->
            val product = products[item.productId]
            val legacyPhoto = Product.entries.firstOrNull { it.name == product?.imagePath } ?: Product.entries.first()
            ShopOrderItem(legacyPhoto, item.quantity, productName = product?.name ?: item.productId,
                unitPriceCents = item.unitPriceCents, productId = item.productId)
        }, model, available, model.items.filter { it.id in pendingSources }.map { it.productId }.toSet(),
            rejected.map { it.productId }.toSet(), eligible, blockedGroups, cart.checkoutError,
            products.filterValues { product ->
                !(com.proyecto.myapplicationtinkuy.BuildConfig.COMMERCIAL_SYNC_ENABLED &&
                    product.ownerId == "unassigned" && Product.entries.any { it.name == product.id })
            }.mapValues { (_, product) -> product.toCartCatalogProduct() })
    }

    private fun newCheckoutId(): String = "cart:" + UUID.randomUUID()

}

private fun ProductEntity.toCartCatalogProduct() = CatalogProduct(
    id = id, ownerId = ownerId, categoryId = categoryId, name = name, description = description,
    priceCents = priceCents, stock = stock, unit = unit, imagePath = imagePath,
    isActive = isActive, producer = producer, region = region, syncStatus = syncStatus,
    lastSyncError = lastSyncError
)

internal fun availableForCart(product: ProductEntity?, buyerId: String): Int =
    if (product == null || !product.isActive || product.ownerId.isBlank() ||
        product.ownerId == buyerId || product.ownerId == "unassigned") 0 else product.stock.coerceIn(0, 999)

internal fun planCartCheckout(
    items: List<CartItem>, products: Map<String, ProductEntity>, available: Map<String, Int>, excludedSources: Set<String>
): Pair<Set<String>, Int> {
    val groups = items.filter { it.id !in excludedSources && it.quantity in 1..available.getValue(it.productId) }
        .groupBy { products.getValue(it.productId).ownerId }
    return groups.values.filter { it.size == 1 }.map { it.single().productId }.toSet() to
        groups.count { it.value.size > 1 }
}
