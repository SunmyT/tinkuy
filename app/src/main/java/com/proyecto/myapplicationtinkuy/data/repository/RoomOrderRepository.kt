package com.proyecto.myapplicationtinkuy.data.repository

import androidx.room.withTransaction
import com.proyecto.myapplicationtinkuy.Product
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.local.dao.OrderWithItems
import com.proyecto.myapplicationtinkuy.data.local.entity.OrderEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.OrderEventEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.OrderItemEntity
import com.proyecto.myapplicationtinkuy.model.order.InvalidOrderTransitionException
import com.proyecto.myapplicationtinkuy.model.order.OrderEvent
import com.proyecto.myapplicationtinkuy.model.order.OrderSourceType
import com.proyecto.myapplicationtinkuy.model.order.OrderStatus
import com.proyecto.myapplicationtinkuy.model.order.ShopOrder
import com.proyecto.myapplicationtinkuy.model.order.ShopOrderItem
import com.proyecto.myapplicationtinkuy.model.order.centsToSoles
import com.proyecto.myapplicationtinkuy.model.order.solesToCents
import com.proyecto.myapplicationtinkuy.sync.SyncStatus
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.map

internal class RoomOrderRepository(
    private val database: AppDatabase,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    private val now: () -> Long = System::currentTimeMillis
) : OrderRepository {
    private val dao = database.orderDao()

    override fun observeByOwner(ownerId: String) = dao.observeByBuyer(ownerId).map { orders ->
        orders.map { it.toModel() }
    }

    override fun observeEvents(orderId: String) = dao.observeEvents(orderId).map { events ->
        events.map { it.toModel() }
    }

    internal suspend fun findByRequest(ownerId: String, requestId: String): ShopOrder? =
        findBySource(ownerId, sourceTypeOf(requestId), requestId)

    private suspend fun findBySource(buyerId: String, type: OrderSourceType, sourceId: String): ShopOrder? =
        dao.findBySource(buyerId, type.name, sourceId)?.toModel()

    override suspend fun createPending(
        ownerId: String,
        requestId: String,
        items: List<ShopOrderItem>
    ): ShopOrder = create(ownerId, UNASSIGNED_PRODUCER, sourceTypeOf(requestId), requestId, items)

    override suspend fun create(
        buyerId: String,
        producerId: String,
        sourceType: OrderSourceType,
        sourceId: String,
        items: List<ShopOrderItem>
    ): ShopOrder {
        require(buyerId.isNotBlank() && producerId.isNotBlank() && sourceId.isNotBlank())
        require(items.isNotEmpty() && items.all { it.quantity > 0 && it.unitPriceCents >= 0 })

        return database.withTransaction {
            findBySource(buyerId, sourceType, sourceId)?.let { return@withTransaction it }

            val order = OrderEntity(
                id = newId(),
                buyerId = buyerId,
                producerId = producerId,
                sourceType = sourceType.name,
                sourceId = sourceId,
                createdEpochDay = LocalDate.now().toEpochDay(),
                status = OrderStatus.PENDING.name,
                shippingCents = 0L,
                syncStatus = SyncStatus.PENDING_CREATE.name
            )
            val lines = items.mapIndexed { index, item ->
                OrderItemEntity(
                    orderId = order.id,
                    position = index,
                    productId = item.productId,
                    quantity = item.quantity,
                    productName = item.productName,
                    unitPriceCents = item.unitPriceCents
                )
            }
            dao.insertOrder(order)
            dao.insertItems(lines)
            dao.insertEvent(
                OrderEventEntity(newId(), order.id, null, OrderStatus.PENDING.name, buyerId, now())
            )
            OrderWithItems(order, lines).toModel()
        }
    }

    override suspend fun updateStatus(orderId: String, next: OrderStatus, actorId: String): ShopOrder {
        require(orderId.isNotBlank() && actorId.isNotBlank())

        return database.withTransaction {
            val current = dao.findById(orderId)
                ?: throw NoSuchElementException("No existe el pedido $orderId")
            val from = OrderStatus.valueOf(current.order.status)
            if (!from.canTransitionTo(next)) throw InvalidOrderTransitionException(from, next)

            // Un pedido que nunca llegó a Firestore sigue siendo una creación pendiente.
            val sync = if (current.order.syncStatus == SyncStatus.PENDING_CREATE.name) {
                SyncStatus.PENDING_CREATE
            } else {
                SyncStatus.PENDING_UPDATE
            }
            dao.updateStatus(orderId, next.name, sync.name)
            dao.insertEvent(OrderEventEntity(newId(), orderId, from.name, next.name, actorId, now()))
            checkNotNull(dao.findById(orderId)).toModel()
        }
    }

    private fun OrderEventEntity.toModel() = OrderEvent(
        id = id,
        orderId = orderId,
        from = fromStatus?.let { OrderStatus.valueOf(it) },
        to = OrderStatus.valueOf(toStatus),
        actorId = actorId,
        createdAt = createdAt
    )

    private fun OrderWithItems.toModel() = ShopOrder(
        id = order.id,
        date = LocalDate.ofEpochDay(order.createdEpochDay),
        status = OrderStatus.valueOf(order.status),
        items = items.sortedBy { it.position }.map {
            ShopOrderItem(
                Product.entries.firstOrNull { product -> product.name == it.productId } ?: Product.Alpaca,
                it.quantity,
                centsToSoles(it.unitPriceCents),
                it.productName,
                it.unitPriceCents,
                it.productId
            )
        },
        shipping = centsToSoles(order.shippingCents),
        shippingCents = order.shippingCents,
        buyerId = order.buyerId,
        producerId = order.producerId,
        sourceType = OrderSourceType.valueOf(order.sourceType),
        sourceId = order.sourceId,
        syncStatus = SyncStatus.valueOf(order.syncStatus)
    )

    private companion object {
        /** El catálogo de ejemplo aún no tiene ID de productor; se asigna cuando Ana migre productos. */
        const val UNASSIGNED_PRODUCER = "unassigned"
        const val PROPOSAL_PREFIX = "sample-proposal:"

        fun sourceTypeOf(requestId: String) =
            if (requestId.startsWith(PROPOSAL_PREFIX)) OrderSourceType.PROPOSAL else OrderSourceType.CART
    }
}
