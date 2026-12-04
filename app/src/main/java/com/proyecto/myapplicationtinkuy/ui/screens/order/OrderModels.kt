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
        OrderStatus.Pending -> "Pendiente"
        OrderStatus.InProgress -> "En preparación"
        OrderStatus.Delivered -> "Entregado"
    }

internal val OrderStatus.detail: String
    get() = when (this) {
        OrderStatus.Pending -> "Esperamos que el productor confirme tu pedido."
        OrderStatus.InProgress -> "El productor está preparando tu pedido."
        OrderStatus.Delivered -> "Tu pedido ya fue entregado."
    }

/** Código corto para mostrar al usuario; el ID completo es un UUID demasiado largo para la pantalla. */
internal val ShopOrder.code: String
    get() = id.take(8).uppercase()

internal enum class OrderFilter(val label: String, val status: OrderStatus?) {
    All("Todos", null),
    Pending("Pendientes", OrderStatus.Pending),
    InProgress("En curso", OrderStatus.InProgress),
    Delivered("Entregados", OrderStatus.Delivered)
}

internal fun Int.quantityLabel(): String =
    if (this == 1) "1 unidad" else "$this unidades"
