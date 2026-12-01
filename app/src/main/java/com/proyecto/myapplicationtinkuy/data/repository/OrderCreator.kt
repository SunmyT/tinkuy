package com.proyecto.myapplicationtinkuy.data.repository

import com.proyecto.myapplicationtinkuy.model.quote.Proposal

/**
 * Contrato entre el módulo de propuestas/carrito (Sunmy) y el de pedidos (Karlita).
 * La implementación vive en el módulo de pedidos.
 */
internal interface OrderCreator {
    /**
     * Debe ser idempotente: si ya existe un pedido con sourceId = proposal.id,
     * devuelve el id de ese pedido en lugar de crear otro.
     * @return el id (String) del pedido.
     */
    suspend fun createFromProposal(buyerId: String, proposal: Proposal): String
}