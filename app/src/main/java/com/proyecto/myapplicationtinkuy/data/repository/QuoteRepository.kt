package com.proyecto.myapplicationtinkuy.data.repository

import com.proyecto.myapplicationtinkuy.data.local.dao.QuoteDao
import com.proyecto.myapplicationtinkuy.data.local.dao.ProductDao
import com.proyecto.myapplicationtinkuy.model.quote.QuoteRequest
import com.proyecto.myapplicationtinkuy.model.quote.QuoteRequestStatus
import com.proyecto.myapplicationtinkuy.data.local.entity.QuoteEntity
import com.proyecto.myapplicationtinkuy.model.quote.MAX_QUOTE_NOTE_LENGTH
import com.proyecto.myapplicationtinkuy.model.quote.ShopQuote
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal interface QuoteRepository {
    fun observeByOwner(ownerId: String): Flow<List<ShopQuote>>

    fun observeRequests(uid: String): Flow<List<QuoteRequest>>

    suspend fun save(
        ownerId: String,
        requestId: String,
        productId: String,
        quantity: Int,
        note: String
    ): ShopQuote
}

internal class RoomQuoteRepository(
    private val dao: QuoteDao,
    private val products: ProductDao,
    private val onChange: (String) -> Unit = {}
) : QuoteRepository {
    override fun observeRequests(uid: String): Flow<List<QuoteRequest>> =
        dao.observeByParticipant(uid).map { rows ->
            rows.map { row ->
                QuoteRequest(row.requestId, row.ownerId, row.producerId, row.productId, row.quantity,
                    row.note, QuoteRequestStatus.valueOf(row.status), row.createdAtMillis, row.updatedAt)
            }
        }
    override fun observeByOwner(ownerId: String): Flow<List<ShopQuote>> =
        dao.observeByOwner(ownerId).map { quotes -> quotes.map(QuoteEntity::toModel) }

    override suspend fun save(
        ownerId: String,
        requestId: String,
        productId: String,
        quantity: Int,
        note: String
    ): ShopQuote {
        require(ownerId.isNotBlank() && requestId.isNotBlank())
        require(quantity > 0 && note.length <= MAX_QUOTE_NOTE_LENGTH)

        val timestamp = System.currentTimeMillis()
        dao.find(ownerId, requestId)?.let { saved ->
            require(saved.productId == productId)
            return saved.toModel()
        }
        val catalogProduct = requireCommercialProduct(products.getById(productId), ownerId)
        require(quantity <= catalogProduct.stock) { "Stock insuficiente. Disponible: ${catalogProduct.stock}." }
        dao.insert(
            QuoteEntity(
                ownerId = ownerId,
                requestId = requestId,
                productId = catalogProduct.id,
                title = catalogProduct.name,
                producer = catalogProduct.producer,
                quantity = quantity,
                note = note.trim(),
                createdAtMillis = timestamp,
                producerId = catalogProduct.ownerId,
                updatedAt = timestamp
            )
        )
        onChange(ownerId)
        return checkNotNull(dao.find(ownerId, requestId)).toModel()
    }
}

private fun QuoteEntity.toModel() = ShopQuote(
    requestId = requestId,
    title = title,
    producer = producer,
    quantity = quantity,
    note = note,
    createdAtMillis = createdAtMillis,
    productId = productId,
    syncStatus = syncStatus
)
