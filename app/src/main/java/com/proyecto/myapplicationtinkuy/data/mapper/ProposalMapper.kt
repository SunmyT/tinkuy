package com.proyecto.myapplicationtinkuy.data.mapper

import com.proyecto.myapplicationtinkuy.data.local.entity.ProposalEntity
import com.proyecto.myapplicationtinkuy.model.quote.Proposal
import com.proyecto.myapplicationtinkuy.model.quote.ProposalStatus
import com.proyecto.myapplicationtinkuy.sync.SyncStatus

// Convierte los importes, las condiciones y el estado guardado de una propuesta al modelo de la aplicación.
internal fun ProposalEntity.toModel() = Proposal(
    id = id,
    requestId = requestId,
    buyerId = buyerId,
    producerId = producerId,
    unitPriceCents = unitPriceCents,
    totalCents = totalCents,
    estimatedDays = estimatedDays,
    validUntil = validUntil,
    status = ProposalStatus.valueOf(status),
    createdAt = createdAt,
    updatedAt = updatedAt,
    remoteDecisionAllowed = syncStatus != SyncStatus.REMOTE_HISTORY.name,
    syncStatus = syncStatus,
    details = details,
    syncError = lastSyncError,
    originalUnitPriceCents = originalUnitPriceCents
)

// Convierte una propuesta en un registro que Room puede guardar.
internal fun Proposal.toEntity(
    syncStatus: SyncStatus,
    lastSyncError: String? = null
) = ProposalEntity(
    id = id,
    requestId = requestId,
    buyerId = buyerId,
    producerId = producerId,
    unitPriceCents = unitPriceCents,
    totalCents = totalCents,
    estimatedDays = estimatedDays,
    validUntil = validUntil,
    status = status.name,
    createdAt = createdAt,
    updatedAt = updatedAt,
    syncStatus = syncStatus.name,
    lastSyncError = lastSyncError,
    details = details,
    originalUnitPriceCents = originalUnitPriceCents
)
