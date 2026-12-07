package com.proyecto.myapplicationtinkuy.data.repository

import com.proyecto.myapplicationtinkuy.model.order.OrderEvent
import com.proyecto.myapplicationtinkuy.model.order.OrderSourceType
import com.proyecto.myapplicationtinkuy.model.order.OrderStatus
import com.proyecto.myapplicationtinkuy.model.order.ShopOrder
import com.proyecto.myapplicationtinkuy.model.order.ShopOrderItem
import kotlinx.coroutines.flow.Flow

internal interface OrderRepository {
    fun observeByOwner(ownerId: String): Flow<List<ShopOrder>>
    /**
     * Contrato de creación para carrito y propuesta aceptada. Es idempotente: repetir la misma
     * combinación comprador + [sourceType] + [sourceId] devuelve el pedido ya creado.
     */
    suspend fun create(
        buyerId: String,
        producerId: String,
        sourceType: OrderSourceType,
        sourceId: String,
        items: List<ShopOrderItem>
    ): ShopOrder

    /**
     * Cambia el estado comercial validando la transición y registrando quién y cuándo.
     * Lanza [com.proyecto.myapplicationtinkuy.model.order.InvalidOrderTransitionException]
     * si la transición no está permitida, y [NoSuchElementException] si el pedido no existe.
     */
    suspend fun updateStatus(orderId: String, next: OrderStatus, actorId: String): ShopOrder

    fun observeEvents(orderId: String): Flow<List<OrderEvent>>

    /** Atajo existente: deduce el origen a partir del identificador de la solicitud. */
    suspend fun createPending(ownerId: String, requestId: String, items: List<ShopOrderItem>): ShopOrder
}
