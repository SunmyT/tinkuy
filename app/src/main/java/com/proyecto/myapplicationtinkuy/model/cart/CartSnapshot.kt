package com.proyecto.myapplicationtinkuy.model.cart

import com.proyecto.myapplicationtinkuy.model.order.ShopOrderItem

internal data class CartSnapshot(
    val checkoutId: String,
    val items: List<ShopOrderItem>,
    val cart: Cart? = null
)
