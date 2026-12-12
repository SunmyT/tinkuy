package com.proyecto.myapplicationtinkuy.ui.quote

import com.proyecto.myapplicationtinkuy.model.quote.Proposal

/** Propuesta + datos de su solicitud, listos para mostrar. */
internal data class ProposalItem(
    val proposal: Proposal,
    val productId: String?,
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