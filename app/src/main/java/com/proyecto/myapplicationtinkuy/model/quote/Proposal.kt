package com.proyecto.myapplicationtinkuy.model.quote

import java.time.LocalDate

internal enum class ProposalStatus {
    PENDING, ACCEPTED, REJECTED, EXPIRED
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
    val updatedAt: Long
) {
    /** Solo se puede aceptar o rechazar mientras esté pendiente y vigente. */
    fun canBeDecidedOn(today: LocalDate): Boolean =
        status == ProposalStatus.PENDING && !today.isAfter(LocalDate.parse(validUntil))
}