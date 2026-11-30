package com.proyecto.myapplicationtinkuy.data.repository

import com.proyecto.myapplicationtinkuy.model.order.ShopOrder
import com.proyecto.myapplicationtinkuy.model.order.ShopOrderItem
import kotlinx.coroutines.flow.Flow

internal interface OrderRepository {
    fun observeByOwner(ownerId: String): Flow<List<ShopOrder>>
    suspend fun createPending(ownerId: String, requestId: String, items: List<ShopOrderItem>): ShopOrder
}
