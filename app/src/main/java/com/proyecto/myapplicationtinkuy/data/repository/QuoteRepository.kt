package com.proyecto.myapplicationtinkuy.data.repository

import com.proyecto.myapplicationtinkuy.Product
import com.proyecto.myapplicationtinkuy.data.local.dao.QuoteDao
import com.proyecto.myapplicationtinkuy.data.local.entity.QuoteEntity
import com.proyecto.myapplicationtinkuy.model.quote.MAX_QUOTE_NOTE_LENGTH
import com.proyecto.myapplicationtinkuy.model.quote.ShopQuote
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal interface QuoteRepository {
    fun observeByOwner(ownerId: String): Flow<List<ShopQuote>>

    suspend fun save(
        ownerId: String,
        requestId: String,
        product: Product,
        quantity: Int,
        note: String
    ): ShopQuote
}

internal class RoomQuoteRepository(private val dao: QuoteDao) : QuoteRepository {
    override fun observeByOwner(ownerId: String): Flow<List<ShopQuote>> =
        dao.observeByOwner(ownerId).map { quotes -> quotes.map(QuoteEntity::toModel) }

    override suspend fun save(
        ownerId: String,
        requestId: String,
        product: Product,
        quantity: Int,
        note: String
    ): ShopQuote {
        require(ownerId.isNotBlank() && requestId.isNotBlank())
        require(quantity > 0 && note.length <= MAX_QUOTE_NOTE_LENGTH)

        dao.insert(
            QuoteEntity(
                ownerId = ownerId,
                requestId = requestId,
                productId = product.name,
                title = product.title,
                producer = product.producer,
                quantity = quantity,
                note = note.trim(),
                createdAtMillis = System.currentTimeMillis()
            )
        )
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
    productId = productId
)
