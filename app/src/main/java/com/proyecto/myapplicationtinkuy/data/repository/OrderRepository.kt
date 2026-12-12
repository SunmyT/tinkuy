package com.proyecto.myapplicationtinkuy.data.repository

import com.proyecto.myapplicationtinkuy.model.order.OrderEvent
import com.proyecto.myapplicationtinkuy.model.order.OrderSourceType
import com.proyecto.myapplicationtinkuy.model.order.OrderStatus
import com.proyecto.myapplicationtinkuy.model.order.ShopOrder
import com.proyecto.myapplicationtinkuy.model.order.ShopOrderItem
import kotlinx.coroutines.flow.Flow

internal interface OrderRepository {
    // Observa los registros que pertenecen a la cuenta indicada.
    fun observeByOwner(ownerId: String): Flow<List<ShopOrder>>
    // Crea un pedido o devuelve el que ya existe para la misma cuenta y origen.
    suspend fun create(
        buyerId: String,
        producerId: String,
        sourceType: OrderSourceType,
        sourceId: String,
        items: List<ShopOrderItem>
    ): ShopOrder

    // Cambia el estado solo si la transición está permitida y registra quién la realizó y cuándo.
    suspend fun updateStatus(orderId: String, next: OrderStatus, actorId: String): ShopOrder

    // Observa los cambios de estado guardados para un pedido.
    fun observeEvents(orderId: String): Flow<List<OrderEvent>>
    // Observa los pedidos que corresponden a la cuenta como compradora o productora.
    fun observeParticipantOrders(uid: String): Flow<List<ShopOrder>>
    // Observa los eventos de los pedidos en los que participa la cuenta.
    fun observeParticipantEvents(uid: String, orderId: String): Flow<List<OrderEvent>>

}
