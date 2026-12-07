package com.proyecto.myapplicationtinkuy.model.cart

internal data class CartItem(
    val id: String,          // UUID, el mismo en Room y Firestore
    val userId: String,      // UID de Firebase Auth
    val productId: String,
    val quantity: Int,
    val updatedAt: Long,
    val unitPriceCents: Long = 0
) {
    val subtotalCents: Long get() = Math.multiplyExact(unitPriceCents, quantity.toLong())
}

internal data class Cart(
    val userId: String,
    val checkoutId: String,
    val items: List<CartItem>
) {
    val totalCents: Long get() = items.fold(0L) { total, item -> Math.addExact(total, item.subtotalCents) }
}