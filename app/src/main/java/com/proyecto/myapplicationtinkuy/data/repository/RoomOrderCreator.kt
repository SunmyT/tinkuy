package com.proyecto.myapplicationtinkuy.data.repository

import com.proyecto.myapplicationtinkuy.Product
import com.proyecto.myapplicationtinkuy.data.local.dao.QuoteDao
import com.proyecto.myapplicationtinkuy.model.order.OrderSourceType
import com.proyecto.myapplicationtinkuy.model.order.ShopOrderItem
import com.proyecto.myapplicationtinkuy.model.quote.Proposal

internal class RoomOrderCreator(
    private val orders: OrderRepository,
    private val quotes: QuoteDao
) : OrderCreator {
    override suspend fun createFromProposal(buyerId: String, proposal: Proposal): String {
        val quote = quotes.find(buyerId, proposal.requestId)
            ?: error("No encontramos la solicitud de esta propuesta.")
        val product = Product.entries.firstOrNull { it.name == quote.productId }
            ?: Product.Alpaca
        val item = ShopOrderItem(
            product = product,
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
