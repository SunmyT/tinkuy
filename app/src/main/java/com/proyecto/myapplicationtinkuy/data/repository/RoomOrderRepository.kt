package com.proyecto.myapplicationtinkuy.data.repository

import androidx.room.withTransaction
import com.proyecto.myapplicationtinkuy.Product
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.local.dao.OrderWithItems
import com.proyecto.myapplicationtinkuy.data.local.entity.OrderEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.OrderItemEntity
import com.proyecto.myapplicationtinkuy.model.order.OrderSourceType
import com.proyecto.myapplicationtinkuy.model.order.OrderStatus
import com.proyecto.myapplicationtinkuy.model.order.ShopOrder
import com.proyecto.myapplicationtinkuy.model.order.ShopOrderItem
import com.proyecto.myapplicationtinkuy.model.order.centsToSoles
import com.proyecto.myapplicationtinkuy.model.order.solesToCents
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.map

internal class RoomOrderRepository(
    private val database: AppDatabase,
    private val newId: () -> String = { UUID.randomUUID().toString() }
) : OrderRepository {
    private val dao = database.orderDao()

    override fun observeByOwner(ownerId: String) = dao.observeByBuyer(ownerId).map { orders ->
        orders.map { it.toModel() }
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
        require(items.isNotEmpty() && items.all { it.quantity > 0 && it.unitPrice >= 0 })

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
                shippingCents = 0L
            )
            val lines = items.mapIndexed { index, item ->
                OrderItemEntity(
                    orderId = order.id,
                    position = index,
                    productId = item.product.name,
                    quantity = item.quantity,
                    productName = item.productName,
                    unitPriceCents = solesToCents(item.unitPrice)
                )
            }
            dao.insertOrder(order)
            dao.insertItems(lines)
            OrderWithItems(order, lines).toModel()
        }
    }

    private fun OrderWithItems.toModel() = ShopOrder(
        id = order.id,
        date = LocalDate.ofEpochDay(order.createdEpochDay),
        status = OrderStatus.valueOf(order.status),
        items = items.sortedBy { it.position }.map {
            ShopOrderItem(
                Product.valueOf(it.productId),
                it.quantity,
                centsToSoles(it.unitPriceCents),
                it.productName
            )
        },
        shipping = centsToSoles(order.shippingCents),
        buyerId = order.buyerId,
        producerId = order.producerId,
        sourceType = OrderSourceType.valueOf(order.sourceType),
        sourceId = order.sourceId
    )

    private companion object {
        /** El catálogo de ejemplo aún no tiene ID de productor; se asigna cuando Ana migre productos. */
        const val UNASSIGNED_PRODUCER = "unassigned"
        const val PROPOSAL_PREFIX = "sample-proposal:"

        fun sourceTypeOf(requestId: String) =
            if (requestId.startsWith(PROPOSAL_PREFIX)) OrderSourceType.PROPOSAL else OrderSourceType.CART
    }
}
