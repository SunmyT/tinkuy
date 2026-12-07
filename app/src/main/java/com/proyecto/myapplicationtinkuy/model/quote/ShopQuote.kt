package com.proyecto.myapplicationtinkuy.model.quote

internal data class ShopQuote(
    val requestId: String,
    val title: String,
    val producer: String,
    val quantity: Int,
    val note: String,
    val createdAtMillis: Long,
    val productId: String = ""
)

internal const val MAX_QUOTE_NOTE_LENGTH = 1000
