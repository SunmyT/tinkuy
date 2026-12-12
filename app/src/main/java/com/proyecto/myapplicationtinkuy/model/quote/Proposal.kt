package com.proyecto.myapplicationtinkuy.model.quote

import java.time.LocalDate

internal const val MAX_PROPOSAL_DETAILS = 1000
internal const val MAX_PROPOSAL_CENTS = 214_748_364_799L

internal enum class ProposalStatus {
    PENDING, ACCEPTED, REJECTED, EXPIRED, REPLACED
}

internal data class Proposal(
    val id: String,              // UUID
    val requestId: String,       // apunta a QuoteRequest.id
    val buyerId: String,
    val producerId: String,
    val unitPriceCents: Long,    // S/ 25.50 = 2550
    val totalCents: Long,
    val estimatedDays: Int,
    val validUntil: String,      // ISO AAAA-MM-DD
    val status: ProposalStatus,
    val createdAt: Long,
    val updatedAt: Long,
    val remoteDecisionAllowed: Boolean = true,
    val syncStatus: String = "PENDING_CREATE",
    val details: String? = null,
    val syncError: String? = null,
    val originalUnitPriceCents: Long? = null
) {
    // Comprueba si la propuesta sigue pendiente y dentro de su vigencia.
    fun canBeDecidedOn(today: LocalDate): Boolean =
        remoteDecisionAllowed && status == ProposalStatus.PENDING && !today.isAfter(LocalDate.parse(validUntil))
}

// Comprueba si una propuesta vigente o aceptada impide enviar otra respuesta.
internal fun Proposal.blocksNewProposal(today: LocalDate): Boolean =
    status == ProposalStatus.ACCEPTED || (status == ProposalStatus.PENDING && syncStatus != "CREATE_REJECTED" &&
        runCatching { !LocalDate.parse(validUntil).isBefore(today) }.getOrDefault(true))
