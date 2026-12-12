package com.proyecto.myapplicationtinkuy.data.repository

import androidx.room.withTransaction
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
import com.proyecto.myapplicationtinkuy.model.order.MAX_CART_ORDER_LINES
import com.proyecto.myapplicationtinkuy.model.order.cartLineIds
import java.util.UUID
import kotlinx.coroutines.flow.map

internal class RoomOrderRepository(
    private val database: AppDatabase,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    private val now: () -> Long = System::currentTimeMillis,
    private val schedule: (String) -> Unit = {}
) : OrderRepository {
    private val dao = database.orderDao()

    // Observa los registros que pertenecen a la cuenta indicada.
    override fun observeByOwner(ownerId: String) = dao.observeByBuyer(ownerId).map { orders ->
        orders.filterNot { it.isLegacyDemo() }.map { it.toModel() }
    }

    // Observa los pedidos que corresponden a la cuenta como compradora o productora.
    override fun observeParticipantOrders(uid: String) = dao.observeByParticipant(uid).map { orders ->
        orders.map { it.toModel() }
    }

    // Observa los eventos de los pedidos en los que participa la cuenta.
    override fun observeParticipantEvents(uid: String, orderId: String) =
        dao.observeParticipantEvents(uid, orderId).map { events -> events.map { it.toModel() } }

    // Observa los cambios de estado guardados para un pedido.
    override fun observeEvents(orderId: String) = dao.observeEvents(orderId).map { events ->
        events.map { it.toModel() }
    }

    // Busca el pedido por cuenta y origen para reutilizarlo en los reintentos.
    internal suspend fun findBySource(buyerId: String, type: OrderSourceType, sourceId: String): ShopOrder? =
        dao.findBySource(buyerId, type.name, sourceId)?.toModel()

    // Registra la compra y sus líneas en Room sin duplicar el pedido si se reintenta.
    override suspend fun create(
        buyerId: String,
        producerId: String,
        sourceType: OrderSourceType,
        sourceId: String,
        items: List<ShopOrderItem>
    ): ShopOrder {
        require(buyerId.isNotBlank() && producerId.isNotBlank() && sourceId.isNotBlank())
        require(producerId != UNASSIGNED_PRODUCER && buyerId != producerId)
        require(items.isNotEmpty() && items.all { it.quantity > 0 && it.unitPriceCents >= 0 })

        return database.withTransaction {
            findBySource(buyerId, sourceType, sourceId)?.let { return@withTransaction it }

            val sourceParts = if (sourceType == OrderSourceType.CART) sourceId.cartLineIds() else listOf(sourceId)
            val stableSource = sourceParts.all { part ->
                runCatching { UUID.fromString(part).toString() == part }.getOrDefault(false)
            }
            if (stableSource) {
                require(items.size == sourceParts.size && items.size <= MAX_CART_ORDER_LINES &&
                    items.distinctBy { it.productId }.size == items.size)
            }
            val order = OrderEntity(
                id = if (stableSource) UUID.nameUUIDFromBytes("$buyerId/${sourceType.name}/$sourceId".toByteArray()).toString()
                else newId(),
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
                    unitPriceCents = item.unitPriceCents,
                    originalUnitPriceCents = item.originalUnitPriceCents
                )
            }
            dao.insertOrder(order)
            dao.insertItems(lines)
            dao.insertEvent(
                OrderEventEntity(
                    if (stableSource) UUID.nameUUIDFromBytes("${order.id}/created".toByteArray()).toString() else newId(),
                    order.id, null, OrderStatus.PENDING.name, buyerId, now()
                )
            )
            OrderWithItems(order, lines).toModel()
        }
    }

    // Cambia el estado del pedido solo cuando la transición está permitida y deja un evento.
    override suspend fun updateStatus(orderId: String, next: OrderStatus, actorId: String): ShopOrder {
        require(orderId.isNotBlank() && actorId.isNotBlank())

        val updated = database.withTransaction {
            val current = dao.findById(orderId)
                ?: throw NoSuchElementException("No existe el pedido $orderId")
            require(current.order.syncStatus != SyncStatus.REMOTE_HISTORY.name) { "El pedido histórico es de solo lectura." }
            if (com.proyecto.myapplicationtinkuy.BuildConfig.COMMERCIAL_SYNC_ENABLED) {
                require(current.order.syncStatus == SyncStatus.SYNCED.name) {
                    "Espera la confirmación del servidor antes de cambiar el estado."
                }
            }
            require(actorId != UNASSIGNED_PRODUCER &&
                (actorId == current.order.buyerId || actorId == current.order.producerId)) {
                "Solo un participante puede cambiar el estado del pedido."
            }
            val from = OrderStatus.valueOf(current.order.status)
            if (!from.canTransitionTo(next)) throw InvalidOrderTransitionException(from, next)
            require(from.canTransitionBy(next, actorId, current.order.buyerId, current.order.producerId)) {
                "La cuenta no puede realizar esta transición."
            }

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
        schedule(actorId)
        return updated
    }

    // Convierte un evento guardado en Room en un cambio de estado del pedido.
    private fun OrderEventEntity.toModel() = OrderEvent(
        id = id,
        orderId = orderId,
        from = fromStatus?.let { OrderStatus.valueOf(it) },
        to = OrderStatus.valueOf(toStatus),
        actorId = actorId,
        createdAt = createdAt
    )

    // Detecta pedidos locales de demostración que no deben sincronizarse.
    private fun OrderWithItems.isLegacyDemo() =
        order.producerId == UNASSIGNED_PRODUCER && order.sourceId.startsWith("sample-proposal:")

    // Combina la cabecera y las líneas de Room en el pedido que usa la pantalla.
    private fun OrderWithItems.toModel() = ShopOrder(
        id = order.id,
        date = LocalDate.ofEpochDay(order.createdEpochDay),
        status = OrderStatus.valueOf(order.status),
        items = items.sortedBy { it.position }.map {
            ShopOrderItem(
                it.quantity,
                it.productName,
                it.unitPriceCents,
                it.productId,
                it.originalUnitPriceCents
            )
        },
        shipping = centsToSoles(order.shippingCents),
        shippingCents = order.shippingCents,
        buyerId = order.buyerId,
        producerId = order.producerId,
        sourceType = OrderSourceType.valueOf(order.sourceType),
        sourceId = order.sourceId,
        syncStatus = SyncStatus.valueOf(order.syncStatus),
        lastSyncError = order.lastSyncError
    )

    private companion object {
        const val UNASSIGNED_PRODUCER = "unassigned"
    }
}
