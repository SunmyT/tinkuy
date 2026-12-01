package com.proyecto.myapplicationtinkuy.data.repository

import com.proyecto.myapplicationtinkuy.data.local.dao.ProposalDao
import com.proyecto.myapplicationtinkuy.data.mapper.toEntity
import com.proyecto.myapplicationtinkuy.data.mapper.toModel
import com.proyecto.myapplicationtinkuy.model.quote.Proposal
import com.proyecto.myapplicationtinkuy.model.quote.ProposalStatus
import com.proyecto.myapplicationtinkuy.sync.SyncStatus
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal interface ProposalRepository {
    fun observeByBuyer(buyerId: String): Flow<List<Proposal>>

    /** La crea el productor. Queda PENDING_CREATE hasta sincronizar. */
    suspend fun create(userId: String, proposal: Proposal)

    /** Solo la compradora, y solo si la propuesta sigue vigente. */
    suspend fun accept(userId: String, proposalId: String): Proposal
    suspend fun reject(userId: String, proposalId: String): Proposal
}

internal class ProposalNotDecidableException : IllegalStateException(
    "La propuesta ya no está vigente o ya fue respondida."
)

internal class RoomProposalRepository(
    private val dao: ProposalDao,
    private val today: () -> LocalDate = { LocalDate.now() },
    private val now: () -> Long = { System.currentTimeMillis() }
) : ProposalRepository {

    override fun observeByBuyer(buyerId: String): Flow<List<Proposal>> =
        dao.observeByBuyer(buyerId).map { rows -> rows.map { it.toModel() } }

    override suspend fun create(userId: String, proposal: Proposal) {
        require(userId.isNotBlank() && proposal.id.isNotBlank() && proposal.requestId.isNotBlank())
        require(userId == proposal.producerId) { "Solo el productor puede enviar la propuesta." }
        require(proposal.unitPriceCents > 0 && proposal.totalCents > 0 && proposal.estimatedDays > 0)
        LocalDate.parse(proposal.validUntil) // falla si no es AAAA-MM-DD

        dao.upsert(proposal.toEntity(SyncStatus.PENDING_CREATE))
    }

    override suspend fun accept(userId: String, proposalId: String) =
        decide(userId, proposalId, ProposalStatus.ACCEPTED)

    override suspend fun reject(userId: String, proposalId: String) =
        decide(userId, proposalId, ProposalStatus.REJECTED)

    private suspend fun decide(userId: String, proposalId: String, newStatus: ProposalStatus): Proposal {
        require(userId.isNotBlank() && proposalId.isNotBlank())

        val row = dao.find(proposalId, userId) ?: throw ProposalNotDecidableException()
        val proposal = row.toModel()
        if (proposal.buyerId != userId || !proposal.canBeDecidedOn(today())) {
            throw ProposalNotDecidableException()
        }

        // Si aún no se subió a la nube, sigue siendo "create"; si ya estaba subida, pasa a "update".
        val sync = if (row.syncStatus == SyncStatus.PENDING_CREATE.name) {
            SyncStatus.PENDING_CREATE
        } else {
            SyncStatus.PENDING_UPDATE
        }
        val updatedAt = now()
        val changed = dao.updateStatus(proposalId, userId, newStatus.name, updatedAt, sync.name)
        if (changed == 0) throw ProposalNotDecidableException()

        return proposal.copy(status = newStatus, updatedAt = updatedAt)
    }
}