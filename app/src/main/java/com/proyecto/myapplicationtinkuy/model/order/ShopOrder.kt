package com.proyecto.myapplicationtinkuy.model.order

import com.proyecto.myapplicationtinkuy.Product
import java.io.Serializable
import java.time.LocalDate

internal enum class OrderStatus {
    Pending, InProgress, Delivered
}

internal data class ShopOrderItem(
    val product: Product,
    val quantity: Int,
    val unitPrice: Int = product.unitPrice
) : Serializable {
    val subtotal: Int get() = quantity * unitPrice
}

internal data class ShopOrder(
    val id: String,
    val date: LocalDate,
    val status: OrderStatus,
    val items: List<ShopOrderItem>,
    val shipping: Int = 0,
    val requestId: String? = null
) {
    val subtotal: Int get() = items.sumOf { it.subtotal }
    val total: Int get() = subtotal + shipping
    val units: Int get() = items.sumOf { it.quantity }
}
