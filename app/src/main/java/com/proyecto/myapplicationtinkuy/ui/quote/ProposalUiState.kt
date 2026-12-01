package com.proyecto.myapplicationtinkuy.ui.quote

import com.proyecto.myapplicationtinkuy.Product
import com.proyecto.myapplicationtinkuy.model.quote.Proposal

/** Propuesta + datos de su solicitud, listos para mostrar. */
internal data class ProposalItem(
    val proposal: Proposal,
    val product: Product?,   // solo para la foto; null si no se encuentra
    val title: String,
    val producer: String,
    val quantity: Int
)

internal data class ProposalUiState(
    val isLoading: Boolean = true,
    /** Solo propuestas pendientes y vigentes. */
    val proposals: List<ProposalItem> = emptyList(),
    val isSaving: Boolean = false,
    val error: String? = null,
    val createdOrderId: String? = null
) {
    val isEmpty: Boolean get() = !isLoading && proposals.isEmpty()
}