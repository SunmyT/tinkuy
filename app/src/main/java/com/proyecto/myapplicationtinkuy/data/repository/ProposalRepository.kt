package com.proyecto.myapplicationtinkuy.data.repository

import androidx.room.withTransaction
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.local.dao.ProposalDao
import com.proyecto.myapplicationtinkuy.data.local.dao.QuoteDao
import com.proyecto.myapplicationtinkuy.data.mapper.toEntity
import com.proyecto.myapplicationtinkuy.data.mapper.toModel
import com.proyecto.myapplicationtinkuy.model.quote.Proposal
import com.proyecto.myapplicationtinkuy.model.quote.MAX_PROPOSAL_CENTS
import com.proyecto.myapplicationtinkuy.model.quote.MAX_PROPOSAL_DETAILS
import com.proyecto.myapplicationtinkuy.model.quote.ProposalStatus
import com.proyecto.myapplicationtinkuy.sync.SyncStatus
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import com.proyecto.myapplicationtinkuy.model.quote.blocksNewProposal
import kotlinx.coroutines.flow.map

internal interface ProposalRepository {
    fun observeByBuyer(buyerId: String): Flow<List<Proposal>>
    fun observeByProducer(producerId: String): Flow<List<Proposal>>

    /** La crea el productor. Queda PENDING_CREATE hasta sincronizar. */
    suspend fun create(userId: String, proposal: Proposal)

    /** Solo la compradora, y solo si la propuesta sigue vigente. */
    suspend fun accept(userId: String, proposalId: String): Proposal
    suspend fun reject(userId: String, proposalId: String): Proposal
}

internal class ProposalNotDecidableException : IllegalStateException(
    "La propuesta ya no está vigente o ya fue respondida."
)

internal class ProposalAlreadyRespondedException : IllegalStateException("Esta solicitud ya tiene una propuesta vigente o aceptada.")

internal class RoomProposalRepository(
    private val dao: ProposalDao,
    private val today: () -> LocalDate = { LocalDate.now(java.time.ZoneId.of("America/Lima")) },
    private val now: () -> Long = { System.currentTimeMillis() },
    private val onChange: (String) -> Unit = {},
    private val requests: QuoteDao? = null,
    private val database: AppDatabase
) : ProposalRepository {

    override fun observeByBuyer(buyerId: String): Flow<List<Proposal>> =
        dao.observeByBuyer(buyerId).map { rows -> rows.map { it.toModel() } }

    override fun observeByProducer(producerId: String): Flow<List<Proposal>> =
        dao.observeByProducer(producerId).map { rows -> rows.map { it.toModel() } }

    override suspend fun create(userId: String, proposal: Proposal) {
        require(userId.isNotBlank() && proposal.id.isNotBlank() && proposal.requestId.isNotBlank())
        require(userId == proposal.producerId) { "Solo el productor puede enviar la propuesta." }
        require(proposal.originalUnitPriceCents?.let { it in 1..MAX_PROPOSAL_CENTS } == true)
        require(proposal.unitPriceCents in 1..MAX_PROPOSAL_CENTS &&
            proposal.totalCents in 1..MAX_PROPOSAL_CENTS && proposal.estimatedDays > 0)
        require(proposal.details == null || proposal.details.length <= MAX_PROPOSAL_DETAILS)
        require(!LocalDate.parse(proposal.validUntil).isBefore(today()))
        require(proposal.status == ProposalStatus.PENDING && proposal.buyerId != userId)
        database.withTransaction {
            if (requests != null) {
                val request = requireNotNull(requests.find(proposal.buyerId, proposal.requestId))
                require(request.producerId == userId && request.status in setOf("PENDING", "PROPOSED"))
                require(Math.multiplyExact(proposal.unitPriceCents, request.quantity.toLong()) == proposal.totalCents)
                val product = requireNotNull(database.productDao().getById(request.productId)) {
                    "El producto ya no está disponible."
                }
                require(product.ownerId == userId && product.isActive) { "El producto ya no está disponible." }
                require(request.quantity <= product.stock) { "Stock insuficiente. Disponible: ${product.stock}." }
            }
            val sent = dao.observeByProducer(userId).first()
            if (sent.any { it.requestId == proposal.requestId && it.toModel().blocksNewProposal(today()) }) {
                throw ProposalAlreadyRespondedException()
            }
            check(dao.insert(proposal.toEntity(SyncStatus.PENDING_CREATE)) != -1L)
        }
        onChange(userId)
    }

    override suspend fun accept(userId: String, proposalId: String) =
        decide(userId, proposalId, ProposalStatus.ACCEPTED)

    override suspend fun reject(userId: String, proposalId: String) =
        decide(userId, proposalId, ProposalStatus.REJECTED)

    private suspend fun decide(userId: String, proposalId: String, newStatus: ProposalStatus): Proposal {
        require(userId.isNotBlank() && proposalId.isNotBlank())

        val row = dao.find(proposalId, userId) ?: throw ProposalNotDecidableException()
        val proposal = row.toModel()
        if (newStatus == ProposalStatus.ACCEPTED && dao.hasAccepted(userId, proposal.requestId)) {
            throw ProposalNotDecidableException()
        }
        if (requests != null) {
            val request = requests.find(userId, proposal.requestId) ?: throw ProposalNotDecidableException()
            if (request.producerId != proposal.producerId ||
                request.status !in setOf("PENDING", "PROPOSED") ||
                Math.multiplyExact(proposal.unitPriceCents, request.quantity.toLong()) != proposal.totalCents
            ) throw ProposalNotDecidableException()
        }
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
        val changed = dao.updateStatus(proposalId, userId, newStatus.name, row.status, updatedAt, sync.name)
        if (changed == 0) throw ProposalNotDecidableException()

        if (newStatus != ProposalStatus.ACCEPTED) onChange(userId)
        return proposal.copy(status = newStatus, updatedAt = updatedAt)
    }
}
