package com.proyecto.myapplicationtinkuy.data.repository

import androidx.room.withTransaction
import com.proyecto.myapplicationtinkuy.Product
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.local.dao.OrderWithItems
import com.proyecto.myapplicationtinkuy.data.local.entity.OrderEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.OrderItemEntity
import com.proyecto.myapplicationtinkuy.model.order.OrderStatus
import com.proyecto.myapplicationtinkuy.model.order.ShopOrder
import com.proyecto.myapplicationtinkuy.model.order.ShopOrderItem
import java.time.LocalDate
import kotlinx.coroutines.flow.map

internal class RoomOrderRepository(private val database: AppDatabase) : OrderRepository {
    private val dao = database.orderDao()

    override fun observeByOwner(ownerId: String) = dao.observeByOwner(ownerId).map { orders ->
        orders.map { it.toModel() }
    }

    internal suspend fun findByRequest(ownerId: String, requestId: String): ShopOrder? =
        dao.findByRequest(ownerId, requestId)?.toModel()

    override suspend fun createPending(
        ownerId: String,
        requestId: String,
        items: List<ShopOrderItem>
    ): ShopOrder {
        require(ownerId.isNotBlank() && requestId.isNotBlank())
        require(items.isNotEmpty() && items.all { it.quantity > 0 && it.unitPrice >= 0 })

        return database.withTransaction {
            findByRequest(ownerId, requestId)?.let { return@withTransaction it }

            val order = OrderEntity(
                id = (dao.lastId() ?: LAST_DEMO_ORDER_ID) + 1,
                ownerId = ownerId,
                requestId = requestId,
                createdEpochDay = LocalDate.now().toEpochDay(),
                status = OrderStatus.Pending.name,
                shipping = 0
            )
            val lines = items.mapIndexed { index, item ->
                OrderItemEntity(order.id, index, item.product.name, item.quantity, item.unitPrice)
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
            ShopOrderItem(Product.valueOf(it.productId), it.quantity, it.unitPrice)
        },
        shipping = order.shipping,
        requestId = order.requestId
    )

    private companion object {
        const val LAST_DEMO_ORDER_ID = 156156
    }
}
