package com.proyecto.myapplicationtinkuy.model.order

import com.proyecto.myapplicationtinkuy.Product
import com.proyecto.myapplicationtinkuy.sync.SyncStatus
import java.io.Serializable
import java.time.LocalDate

/**
 * Estado COMERCIAL del pedido (contrato común del equipo). La UI muestra etiquetas en español
 * (ver OrderModels.kt). Los nombres se guardan tal cual en Room.
 */
internal enum class OrderStatus {
    PENDING, CONFIRMED, IN_PRODUCTION, SHIPPED, DELIVERED, CANCELED;

    /** Transiciones permitidas desde este estado. */
    val allowedNext: Set<OrderStatus>
        get() = when (this) {
            PENDING -> setOf(CONFIRMED, CANCELED)
            CONFIRMED -> setOf(IN_PRODUCTION, CANCELED)
            IN_PRODUCTION -> setOf(SHIPPED)
            SHIPPED -> setOf(DELIVERED)
            DELIVERED, CANCELED -> emptySet()
        }

    fun canTransitionTo(next: OrderStatus): Boolean = next in allowedNext

    fun canTransitionBy(next: OrderStatus, actor: String, buyer: String, producer: String): Boolean {
        if (!canTransitionTo(next) || actor.isBlank() || actor == "unassigned") return false
        return when (next) {
            CANCELED -> actor == buyer || actor == producer
            DELIVERED -> actor == buyer
            CONFIRMED, IN_PRODUCTION, SHIPPED -> actor == producer
            PENDING -> false
        }
    }

    val isFinal: Boolean get() = allowedNext.isEmpty()

    /** Posición en la línea de seguimiento (0..4). Un pedido cancelado no avanza: null. */
    val stage: Int? get() = if (this == CANCELED) null else ordinal
}

/**
 * Línea del pedido. [productName] y [unitPrice] son una COPIA histórica tomada al comprar:
 * no se recalculan con el catálogo actual. [unitPrice] se expone en soles enteros porque la UI
 * actual trabaja así; en Room se guarda en céntimos (ver OrderMoney.kt).
 */
internal data class ShopOrderItem(
    val product: Product,
    val quantity: Int,
    val unitPrice: Int = product.unitPrice,
    val productName: String = product.title,
    val unitPriceCents: Long = unitPrice.toLong() * 100,
    val productId: String = product.name,
    val originalUnitPriceCents: Long? = null
) : Serializable {
    val subtotal: Int get() = quantity * unitPrice
    val subtotalCents: Long get() = Math.multiplyExact(quantity.toLong(), unitPriceCents)
}

/** Se lanza al intentar un cambio de estado que el contrato no permite (por ejemplo PENDING -> DELIVERED). */
internal class InvalidOrderTransitionException(
    val from: OrderStatus,
    val to: OrderStatus
) : IllegalStateException("Transición de pedido no permitida: $from -> $to")

/** Registro de un cambio de estado: quién, cuándo y de qué estado a cuál. [from] es null en la creación. */
internal data class OrderEvent(
    val id: String,
    val orderId: String,
    val from: OrderStatus?,
    val to: OrderStatus,
    val actorId: String,
    val createdAt: Long
)

/** De dónde nace el pedido: confirmación del carrito o propuesta aceptada. */
internal enum class OrderSourceType { CART, PROPOSAL }

internal data class ShopOrder(
    val id: String,
    val date: LocalDate,
    val status: OrderStatus,
    val items: List<ShopOrderItem>,
    val shipping: Int = 0,
    val buyerId: String = "",
    val producerId: String = "",
    val sourceType: OrderSourceType = OrderSourceType.CART,
    val sourceId: String = "",
    val syncStatus: SyncStatus = SyncStatus.PENDING_CREATE,
    val shippingCents: Long = shipping.toLong() * 100,
    val lastSyncError: String? = null
) {
    /** Compatibilidad con el código que identificaba el origen como `requestId`. */
    val requestId: String? get() = sourceId.takeIf { it.isNotEmpty() }

    val subtotal: Int get() = items.sumOf { it.subtotal }
    val total: Int get() = subtotal + shipping
    val subtotalCents: Long get() = items.fold(0L) { total, item -> Math.addExact(total, item.subtotalCents) }
    val totalCents: Long get() = Math.addExact(subtotalCents, shippingCents)
    val units: Int get() = items.sumOf { it.quantity }
}
