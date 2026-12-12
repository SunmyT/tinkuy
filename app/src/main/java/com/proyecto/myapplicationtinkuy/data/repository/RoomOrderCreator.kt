package com.proyecto.myapplicationtinkuy.data.repository

import com.proyecto.myapplicationtinkuy.data.local.dao.QuoteDao
import com.proyecto.myapplicationtinkuy.model.order.OrderSourceType
import com.proyecto.myapplicationtinkuy.model.order.ShopOrderItem
import com.proyecto.myapplicationtinkuy.model.quote.Proposal

internal class RoomOrderCreator(
    private val orders: OrderRepository,
    private val quotes: QuoteDao
) : OrderCreator {
    // Genera un pedido a partir de la propuesta aceptada sin duplicar su origen.
    override suspend fun createFromProposal(buyerId: String, proposal: Proposal): String {
        val quote = quotes.find(buyerId, proposal.requestId)
            ?: error("No encontramos la solicitud de esta propuesta.")
        val item = ShopOrderItem(
            quantity = quote.quantity,
            productName = quote.title,
            unitPriceCents = proposal.unitPriceCents,
            productId = quote.productId,
            originalUnitPriceCents = proposal.originalUnitPriceCents
        )
        return orders.create(
            buyerId, proposal.producerId, OrderSourceType.PROPOSAL, proposal.id, listOf(item)
        ).id
    }
}
