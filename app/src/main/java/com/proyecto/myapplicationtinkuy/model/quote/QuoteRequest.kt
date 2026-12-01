package com.proyecto.myapplicationtinkuy.model.quote

internal enum class QuoteRequestStatus {
    PENDING, PROPOSED, ACCEPTED, REJECTED, CANCELED
}

internal data class QuoteRequest(
    val id: String,          // UUID
    val buyerId: String,
    val producerId: String,
    val productId: String,
    val quantity: Int,
    val details: String,
    val status: QuoteRequestStatus,
    val createdAt: Long,
    val updatedAt: Long
)