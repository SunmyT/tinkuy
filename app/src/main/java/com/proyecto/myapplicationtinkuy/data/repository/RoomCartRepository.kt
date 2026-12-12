package com.proyecto.myapplicationtinkuy.data.repository

import androidx.room.withTransaction
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.local.dao.CartWithItems
import com.proyecto.myapplicationtinkuy.data.local.entity.CartEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.CartItemEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.ProductEntity
import com.proyecto.myapplicationtinkuy.data.mapper.UNASSIGNED_OWNER
import com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct
import com.proyecto.myapplicationtinkuy.model.cart.CartSnapshot
import com.proyecto.myapplicationtinkuy.model.cart.Cart
import com.proyecto.myapplicationtinkuy.model.cart.CartItem
import com.proyecto.myapplicationtinkuy.model.order.ShopOrder
import com.proyecto.myapplicationtinkuy.model.order.ShopOrderItem
import com.proyecto.myapplicationtinkuy.model.order.OrderSourceType
import com.proyecto.myapplicationtinkuy.model.quote.MAX_PROPOSAL_CENTS
import com.proyecto.myapplicationtinkuy.model.order.MAX_CART_ORDER_LINES
import com.proyecto.myapplicationtinkuy.model.order.cartLineIds
import com.proyecto.myapplicationtinkuy.model.order.newCommercialId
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

    // Observa los registros que pertenecen a la cuenta indicada.
    override fun observeByOwner(ownerId: String): Flow<CartSnapshot> = flow {
        require(ownerId.isNotBlank())
        database.withTransaction { getOrProvision(ownerId) }
        emitAll(combine(dao.observeByOwner(ownerId).filterNotNull(), database.productDao().observeAll(),
            orderDao.observePendingCartSources(ownerId)) { cart, products, pending ->
            val snapshot = cart.snapshot(products.associateBy { it.id }, pending.flatMap { it.sourceId.cartLineIds() }.toSet())
            snapshot.copy(checkoutError = snapshot.checkoutError ?: pending.firstNotNullOfOrNull { it.lastSyncError })
        })
    }

    // Ajusta la cantidad de un producto sin superar las unidades disponibles.
    override suspend fun changeQuantity(ownerId: String, productId: String, delta: Int) {
        require(ownerId.isNotBlank())
        database.withTransaction {
            val current = getOrProvision(ownerId)
            val existing = current.items.firstOrNull { it.productId == productId }
            if (existing != null) {
                val pending = orderDao.pending(ownerId).any {
                    it.order.sourceType == "CART" && it.order.buyerId == ownerId &&
                        existing.id in it.order.sourceId.cartLineIds()
                }
                require(!pending) {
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
                existing?.id ?: newCommercialId(),
                maxOf(System.currentTimeMillis(), (existing?.updatedAt ?: 0) + 1), status))
            dao.setCheckoutId(ownerId, newCheckoutId())
            dao.setCheckoutError(ownerId, null)
        }
        onChange(ownerId)
    }

    // Solicita la compra de los grupos válidos y conserva las líneas pendientes o rechazadas.
    override suspend fun checkout(ownerId: String, checkoutId: String): ShopOrder {
        require(ownerId.isNotBlank() && checkoutId.isNotBlank())
        val saved = database.withTransaction {
            val cart = getOrProvision(ownerId)
            val lines = cart.items.filter { it.syncStatus != "PENDING_DELETE" }
            val products = lines.mapNotNull { database.productDao().getById(it.productId) }.associateBy { it.id }
            val existing = orderDao.pending(ownerId).filter {
                it.order.sourceType == "CART" && it.order.buyerId == ownerId && it.order.syncStatus == "PENDING_CREATE"
            }
            val current = cart.snapshot(products, existing.flatMap { it.order.sourceId.cartLineIds() }.toSet())
            if (current.checkoutId != checkoutId || current.items.isEmpty()) throw CartChangedException()

            if (current.checkoutProducts.isEmpty()) {
                val pending = existing.firstOrNull { it.order.syncStatus == "PENDING_CREATE" }
                require(pending != null) { "No hay líneas disponibles para confirmar. Revisa el stock y los grupos del carrito." }
                return@withTransaction orders.findBySource(ownerId, OrderSourceType.CART, pending.order.sourceId)
                    ?: error("La solicitud cambió durante la confirmación.")
            }
            dao.setCheckoutError(ownerId, null)
            val byProduct = lines.associateBy { it.productId }
            current.items.filter { it.productId in current.checkoutProducts }
                .groupBy { products.getValue(it.productId).ownerId }
                .map { (producerId, items) ->
                    val sorted = items.sortedBy { byProduct.getValue(it.productId).id }
                    val sourceId = sorted.joinToString("_") { byProduct.getValue(it.productId).id }
                    orders.create(ownerId, producerId, OrderSourceType.CART, sourceId, sorted)
                }.first()
        }
        onChange(ownerId)
        return saved
    }

    // Conserva la cabecera dentro de la transacción aunque el carrito se quede sin líneas.
    // Recupera el carrito de la cuenta o crea su cabecera cuando todavía no existe.
    private suspend fun getOrProvision(ownerId: String): CartWithItems {
        dao.findByOwner(ownerId)?.let { return it }
        val cart = CartEntity(ownerId, newCheckoutId())
        dao.insertCart(cart)
        return CartWithItems(cart, emptyList())
    }

    // Construye el estado del carrito a partir de la cabecera y sus líneas guardadas.
    private fun CartWithItems.snapshot(products: Map<String, ProductEntity>, pendingSources: Set<String>): CartSnapshot {
        val visibleItems = items.filter { row ->
            val product = products[row.productId]
            row.syncStatus != "PENDING_DELETE" && product != null && product.ownerId.isNotBlank() &&
                product.ownerId != UNASSIGNED_OWNER && product.syncStatus != "RETIRED"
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
        val oversizedGroups = model.items.mapNotNull { products[it.productId]?.ownerId }
            .groupingBy { it }.eachCount().count { it.value > MAX_CART_ORDER_LINES }
        return CartSnapshot(model.checkoutId, model.items.map { item ->
            val product = products[item.productId]
            ShopOrderItem(item.quantity, productName = product?.name ?: item.productId,
                unitPriceCents = item.unitPriceCents, productId = item.productId)
        }, model, available, model.items.filter { it.id in pendingSources }.map { it.productId }.toSet(),
            rejected.associate { it.productId to checkNotNull(it.checkoutRejection) }, eligible, blockedGroups, cart.checkoutError,
            products.filterValues { it.ownerId != "unassigned" }.mapValues { (_, product) -> product.toCartCatalogProduct() },
            oversizedProducerGroups = oversizedGroups)
    }

    // Genera el identificador que permite reconocer un reintento del carrito.
    private fun newCheckoutId(): String = "cart:" + UUID.randomUUID()

}

// Convierte un producto local en los datos de catálogo que necesita el carrito.
private fun ProductEntity.toCartCatalogProduct() = CatalogProduct(
    id = id, ownerId = ownerId, categoryId = categoryId, name = name, description = description,
    priceCents = priceCents, stock = stock, unit = unit, imagePath = imagePath,
    isActive = isActive, producer = "", syncStatus = syncStatus,
    lastSyncError = lastSyncError
)

// Calcula las unidades que se pueden elegir en el carrito con el stock actual.
internal fun availableForCart(product: ProductEntity?, buyerId: String): Int =
    if (product == null || !product.isActive || product.ownerId.isBlank() ||
        product.ownerId == buyerId || product.ownerId == "unassigned") 0 else product.stock.coerceIn(0, 999)

// Agrupa las líneas válidas por productor y mantiene en el carrito las que no se pueden comprar.
internal fun planCartCheckout(
    items: List<CartItem>, products: Map<String, ProductEntity>, available: Map<String, Int>, excludedSources: Set<String>
): Pair<Set<String>, Int> {
    val groups = items.groupBy { products[it.productId]?.ownerId }
    val eligible = groups.values.filter { lines ->
        lines.size <= MAX_CART_ORDER_LINES && lines.all {
            it.id !in excludedSources && it.quantity in 1..available.getValue(it.productId) &&
                it.unitPriceCents in 1..MAX_PROPOSAL_CENTS
        } && lines.sumOf { it.subtotalCents } in 1..MAX_PROPOSAL_CENTS
    }
    return eligible.flatten().map { it.productId }.toSet() to (groups.size - eligible.size)
}
