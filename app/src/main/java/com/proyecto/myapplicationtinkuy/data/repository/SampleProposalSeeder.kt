package com.proyecto.myapplicationtinkuy.data.repository

import com.proyecto.myapplicationtinkuy.Product
import com.proyecto.myapplicationtinkuy.data.local.dao.ProposalDao
import com.proyecto.myapplicationtinkuy.data.local.dao.QuoteDao
import com.proyecto.myapplicationtinkuy.data.local.entity.ProposalEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.QuoteEntity
import com.proyecto.myapplicationtinkuy.model.quote.ProposalStatus
import com.proyecto.myapplicationtinkuy.sync.SyncStatus
import java.time.LocalDate

/**
 * TEMPORAL: crea solicitudes y propuestas de prueba solo en Room.
 * Borrar cuando exista el flujo real del productor. Sus IDs empiezan con "sample-"
 * y NUNCA deben sincronizarse a Firestore.
 */
internal class SampleProposalSeeder(
    private val quotes: QuoteDao,
    private val proposals: ProposalDao,
    private val now: () -> Long = { System.currentTimeMillis() },
    private val today: () -> LocalDate = { LocalDate.now() }
) {
    suspend fun seed(buyerId: String) {
        require(buyerId.isNotBlank())
        val validUntil = today().plusDays(7).toString()
        listOf(Product.Alpaca to 4, Product.Sheep to 2, Product.Retablo to 2).forEach { (product, quantity) ->
            val requestId = "sample-request-$buyerId-${product.name}"
            val proposalId = "sample-proposal-$buyerId-${product.name}"
            if (proposals.find(proposalId, buyerId) != null) return@forEach

            val time = now()
            quotes.insert(
                QuoteEntity(
                    ownerId = buyerId,
                    requestId = requestId,
                    productId = product.name,
                    title = product.title,
                    producer = product.producer,
                    quantity = quantity,
                    note = "Solicitud de prueba",
                    createdAtMillis = time
                )
            )
            val unitCents = product.unitPrice * 100L
            proposals.upsert(
                ProposalEntity(
                    id = proposalId,
                    requestId = requestId,
                    buyerId = buyerId,
                    producerId = "sample-producer",
                    unitPriceCents = unitCents,
                    totalCents = unitCents * quantity,
                    estimatedDays = 7,
                    validUntil = validUntil,
                    status = ProposalStatus.PENDING.name,
                    createdAt = time,
                    updatedAt = time,
                    syncStatus = SyncStatus.SYNCED.name
                )
            )
        }
    }
}