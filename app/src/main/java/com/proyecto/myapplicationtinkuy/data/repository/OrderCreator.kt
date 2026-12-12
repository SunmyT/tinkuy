package com.proyecto.myapplicationtinkuy.data.repository

import com.proyecto.myapplicationtinkuy.model.quote.Proposal

// Conecta una propuesta aceptada con la creación de su pedido.
internal interface OrderCreator {
    // Recupera el pedido de una propuesta aceptada si ya existe o lo crea una sola vez.
    suspend fun createFromProposal(buyerId: String, proposal: Proposal): String
}