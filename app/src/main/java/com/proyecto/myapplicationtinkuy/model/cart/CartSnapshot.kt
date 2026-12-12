package com.proyecto.myapplicationtinkuy.model.cart

import com.proyecto.myapplicationtinkuy.model.order.ShopOrderItem
import com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct

internal data class CartSnapshot(
    val checkoutId: String,
    val items: List<ShopOrderItem>,
    val cart: Cart? = null,
    val available: Map<String, Int> = emptyMap(),
    val pendingProducts: Set<String> = emptySet(),
    val rejectionByProduct: Map<String, String> = emptyMap(),
    val checkoutProducts: Set<String> = emptySet(),
    val blockedProducerGroups: Int = 0,
    val checkoutError: String? = null,
    val productDetails: Map<String, CatalogProduct> = emptyMap(),
    val oversizedProducerGroups: Int = 0
) {
    val rejectedProducts: Set<String> get() = rejectionByProduct.keys
}
