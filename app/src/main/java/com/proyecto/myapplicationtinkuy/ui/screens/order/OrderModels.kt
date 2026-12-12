package com.proyecto.myapplicationtinkuy.ui.order

import com.proyecto.myapplicationtinkuy.model.order.OrderStatus
import com.proyecto.myapplicationtinkuy.model.order.ShopOrder
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val dateFormat = DateTimeFormatter.ofPattern(
    "d 'de' MMMM 'de' uuuu",
    Locale.forLanguageTag("es-PE")
)

internal val OrderStatus.label: String
    get() = when (this) {
        OrderStatus.PENDING -> "Pendiente"
        OrderStatus.CONFIRMED -> "Confirmado"
        OrderStatus.IN_PRODUCTION -> "En producción"
        OrderStatus.SHIPPED -> "Enviado"
        OrderStatus.DELIVERED -> "Entregado"
        OrderStatus.CANCELED -> "Cancelado"
    }

internal val OrderStatus.detail: String
    get() = when (this) {
        OrderStatus.PENDING -> "Esperamos que el productor confirme tu pedido."
        OrderStatus.CONFIRMED -> "El productor confirmó tu pedido."
        OrderStatus.IN_PRODUCTION -> "El productor está preparando tu pedido."
        OrderStatus.SHIPPED -> "Tu pedido va en camino."
        OrderStatus.DELIVERED -> "Tu pedido ya fue entregado."
        OrderStatus.CANCELED -> "Este pedido fue cancelado."
    }

/** Etiquetas de la línea de seguimiento, en el mismo orden que [OrderStatus.stage]. */
internal val trackingStages = listOf(
    "Pedido recibido",
    "Pedido confirmado",
    "En producción",
    "Pedido enviado",
    "Entrega completada"
)

/** Código corto para mostrar al usuario; el ID completo es un UUID demasiado largo para la pantalla. */
internal val ShopOrder.code: String
    get() = id.take(8).uppercase()

internal enum class OrderFilter(val label: String, val statuses: Set<OrderStatus>?) {
    All("Todos", null),
    Pending("Pendientes", setOf(OrderStatus.PENDING)),
    InProgress(
        "En curso",
        setOf(OrderStatus.CONFIRMED, OrderStatus.IN_PRODUCTION, OrderStatus.SHIPPED)
    ),
    Delivered("Entregados", setOf(OrderStatus.DELIVERED));

    // Los cancelados solo aparecen en "Todos".
    // Comprueba si el estado del pedido pertenece al filtro seleccionado.
    fun matches(status: OrderStatus): Boolean = statuses == null || status in statuses
}

// Escoge el texto de unidades según la cantidad indicada.
internal fun Int.quantityLabel(): String =
    if (this == 1) "1 unidad" else "$this unidades"
