package com.proyecto.myapplicationtinkuy.data.repository

import com.proyecto.myapplicationtinkuy.Product
import com.proyecto.myapplicationtinkuy.data.local.dao.QuoteDao
import com.proyecto.myapplicationtinkuy.model.order.ShopOrderItem
import com.proyecto.myapplicationtinkuy.model.quote.Proposal

/**
 * PROVISIONAL: adaptador sobre el OrderRepository actual (pedidos con ID Int y precios en soles).
 * Cuando Karlita migre Order a String/céntimos, se reemplaza esta clase por la suya.
 */
internal class RoomOrderCreator(
    private val orders: OrderRepository,
    private val quotes: QuoteDao
) : OrderCreator {

    override suspend fun createFromProposal(buyerId: String, proposal: Proposal): String {
        val quote = quotes.find(buyerId, proposal.requestId)
            ?: error("No encontramos la solicitud de esta propuesta.")
        val product = Product.entries.firstOrNull { it.name == quote.productId }
            ?: error("El producto de la solicitud ya no está disponible.")

        require(proposal.unitPriceCents % 100L == 0L) {
            "El pedido actual solo admite precios en soles enteros."
        }
        val item = ShopOrderItem(
            product = product,
            quantity = quote.quantity,
            unitPrice = (proposal.unitPriceCents / 100L).toInt()
        )

        // El requestId "proposal:<id>" hace que reintentar no duplique el pedido.
        val order = orders.createPending(buyerId, PROPOSAL_SOURCE_PREFIX + proposal.id, listOf(item))
        return order.id.toString()
    }

    private companion object {
        const val PROPOSAL_SOURCE_PREFIX = "proposal:"
    }
}