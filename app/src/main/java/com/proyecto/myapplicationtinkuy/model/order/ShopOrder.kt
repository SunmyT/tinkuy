package com.proyecto.myapplicationtinkuy.model.order

import com.proyecto.myapplicationtinkuy.sync.SyncStatus
import java.io.Serializable
import java.time.LocalDate

// Define los estados del pedido que se guardan en Room y se muestran en el seguimiento.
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

    // Comprueba si el estado siguiente está permitido desde el estado actual.
    fun canTransitionTo(next: OrderStatus): Boolean = next in allowedNext

    // Comprueba si el participante indicado puede realizar el cambio de estado.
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
 * Guarda el nombre y el precio en céntimos que tenía la línea al confirmar la compra.
 */
internal data class ShopOrderItem(
    val quantity: Int,
    val productName: String,
    val unitPriceCents: Long,
    val productId: String,
    val originalUnitPriceCents: Long? = null
) : Serializable {
    val subtotal: Int get() = quantity * centsToSoles(unitPriceCents)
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

internal const val MAX_CART_ORDER_LINES = 3

// Separa los identificadores de las líneas guardadas en el origen de un pedido agrupado.
internal fun String.cartLineIds(): List<String> = split('_')
