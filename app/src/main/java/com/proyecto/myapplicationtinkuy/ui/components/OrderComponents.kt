
package com.proyecto.myapplicationtinkuy.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.proyecto.myapplicationtinkuy.AppIcon
import com.proyecto.myapplicationtinkuy.TinkuyIcon
import com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct
import com.proyecto.myapplicationtinkuy.model.order.formatCents
import com.proyecto.myapplicationtinkuy.model.order.OrderEvent
import com.proyecto.myapplicationtinkuy.model.order.OrderStatus
import com.proyecto.myapplicationtinkuy.model.order.PriceComparison
import com.proyecto.myapplicationtinkuy.model.order.ShopOrderItem
import com.proyecto.myapplicationtinkuy.sync.SyncStatus
import com.proyecto.myapplicationtinkuy.ui.order.dateFormat
import com.proyecto.myapplicationtinkuy.ui.order.label
import com.proyecto.myapplicationtinkuy.ui.order.trackingStages
import com.proyecto.myapplicationtinkuy.ui.order.quantityLabel
import com.proyecto.myapplicationtinkuy.ui.theme.AppBackground
import com.proyecto.myapplicationtinkuy.ui.theme.Ink
import com.proyecto.myapplicationtinkuy.ui.theme.Line
import com.proyecto.myapplicationtinkuy.ui.theme.Muted
import com.proyecto.myapplicationtinkuy.ui.theme.TinkuyGreen
import com.proyecto.myapplicationtinkuy.ui.theme.OrderPendingBackground
import com.proyecto.myapplicationtinkuy.ui.theme.OrderPendingText
import com.proyecto.myapplicationtinkuy.ui.theme.OrderInProgressBackground
import com.proyecto.myapplicationtinkuy.ui.theme.OrderInProgressText
import java.time.Instant
import java.time.ZoneId

@Composable
// Muestra una etiqueta con el estado comercial del pedido.
internal fun OrderBadge(status: OrderStatus) {
    val (background, foreground) = when (status) {
        OrderStatus.PENDING ->
            OrderPendingBackground to OrderPendingText

        OrderStatus.CONFIRMED, OrderStatus.IN_PRODUCTION, OrderStatus.SHIPPED ->
            OrderInProgressBackground to OrderInProgressText

        OrderStatus.DELIVERED ->
            AppBackground to TinkuyGreen

        OrderStatus.CANCELED ->
            AppBackground to Muted
    }

    Surface(
        color = background,
        contentColor = foreground,
        shape = CircleShape
    ) {
        Text(
            status.label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
// Agrupa los datos de seguimiento en un bloque de la pantalla.
internal fun OrderSection(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = Color.White,
        border = BorderStroke(1.dp, Line)
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            content()
        }
    }
}

@Composable
// Dibuja el avance del pedido según su estado y los eventos registrados.
internal fun OrderTimeline(status: OrderStatus, events: List<OrderEvent>, syncStatus: SyncStatus) {
    val hasPendingEvent = syncStatus in setOf(SyncStatus.PENDING_CREATE, SyncStatus.PENDING_UPDATE)
    val recorded = if (hasPendingEvent) events.dropLast(1) else events
    if (status == OrderStatus.CANCELED) {
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer, RoundedCornerShape(12.dp))
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val color = MaterialTheme.colorScheme.onErrorContainer
            TinkuyIcon(AppIcon.Close, tint = color)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    if (hasPendingEvent) "Cancelación pendiente de sincronizar" else "Pedido cancelado",
                    color = color, style = MaterialTheme.typography.titleSmall
                )
                recorded.lastOrNull { it.to == OrderStatus.CANCELED }?.let {
                    Text(it.trackingDate(), color = color, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        return
    }

    val delivered = status == OrderStatus.DELIVERED
    val current = when {
        delivered -> trackingStages.lastIndex
        hasPendingEvent -> recorded.lastOrNull()?.to?.stage
        else -> status.stage
    }
    Row(
        Modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = if (current == null) "Seguimiento pendiente de sincronizar"
            else "Etapa ${current + 1} de ${trackingStages.size}"
        },
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        trackingStages.indices.forEach { index ->
            Box(
                Modifier.weight(1f).height(5.dp).clip(CircleShape).background(
                    when {
                        delivered -> TinkuyGreen
                        index == current -> TinkuyGreen.copy(alpha = 0.60f)
                        current != null && index < current -> TinkuyGreen
                        else -> Line
                    }
                )
            )
        }
    }
    Column {
        timelineDetails.forEachIndexed { index, (stage, icon, description) ->
            val complete = delivered || current != null && index < current
            val active = !delivered && index == current
            val last = index == timelineDetails.lastIndex
            val event = recorded.lastOrNull { it.to == stage }
            Row(
                Modifier.fillMaxWidth()
                    .drawBehind {
                        val x = 18.dp.toPx()
                        val start = if (index == 0) x else 0f
                        val end = if (last) x else size.height
                        if (end > start) drawLine(
                            if (delivered) TinkuyGreen
                            else if (complete) TinkuyGreen.copy(alpha = 0.35f) else Line,
                            Offset(x, start), Offset(x, end), 2.dp.toPx()
                        )
                    }
                    .semantics(mergeDescendants = true) {
                        stateDescription = when {
                            active -> "Etapa actual"
                            complete -> "Etapa completada"
                            else -> "Etapa pendiente"
                        }
                    }
                    .padding(bottom = if (last) 0.dp else 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    modifier = Modifier.size(36.dp),
                    shape = CircleShape,
                    color = when {
                        complete -> TinkuyGreen
                        active -> TinkuyGreen.copy(alpha = 0.12f)
                        else -> AppBackground
                    },
                    border = if (active) BorderStroke(1.5.dp, TinkuyGreen) else null
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        TinkuyIcon(icon, Modifier.size(18.dp), tint = when {
                            complete -> Color.White
                            active -> TinkuyGreen
                            else -> Muted
                        })
                    }
                }
                Column(Modifier.weight(1f).padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(trackingStages[index], color = if (active || complete) Ink else Muted,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        style = MaterialTheme.typography.bodyMedium)
                    Text(description, color = Muted, style = MaterialTheme.typography.bodySmall)
                    event?.let { Text(it.trackingDate(), color = Muted, style = MaterialTheme.typography.labelMedium) }
                }
            }
        }
    }
}

private val timelineDetails = listOf(
    Triple(OrderStatus.PENDING, AppIcon.Clipboard, "Registro del pedido."),
    Triple(OrderStatus.CONFIRMED, AppIcon.Check, "Confirmación del productor."),
    Triple(OrderStatus.IN_PRODUCTION, AppIcon.Tool, "Preparación de los productos."),
    Triple(OrderStatus.SHIPPED, AppIcon.Truck, "Envío al comprador."),
    Triple(OrderStatus.DELIVERED, AppIcon.PackageCheck, "Entrega confirmada por el comprador.")
)

// Da formato a la fecha de un evento para mostrarla en el seguimiento.
private fun OrderEvent.trackingDate(): String =
    Instant.ofEpochMilli(createdAt).atZone(ZoneId.systemDefault()).toLocalDate().format(dateFormat)

@Composable
// Muestra una línea del pedido con su cantidad, imagen y precio guardado.
internal fun TrackingItem(item: ShopOrderItem, comparison: PriceComparison?, product: CatalogProduct?) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val thumbnail = Modifier.size(56.dp).clip(RoundedCornerShape(10.dp))
        when {
            product != null && product.imagePath.isNotBlank() -> Thumb(product, thumbnail)
            else -> ProductPhotoPlaceholder(thumbnail)
        }

        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                item.productName,
                color = Ink,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )

            Text(
                item.quantity.quantityLabel(),
                color = Muted,
                style = MaterialTheme.typography.bodySmall
            )
            if (comparison != null) {
                item.originalUnitPriceCents?.let { OriginalPrice(it, comparison.differenceCents > 0) }
                Text("Precio acordado: ${formatCents(item.unitPriceCents)}", style = MaterialTheme.typography.bodySmall)
                PriceDifference(comparison, showSavings = false)
            } else {
                Text(formatCents(item.unitPriceCents), color = Ink, style = MaterialTheme.typography.bodyMedium)
            }
            if (item.quantity > 1) {
                Text("Subtotal: ${formatCents(item.subtotalCents)}", color = Ink, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
// Muestra una fila de importes en el resumen del pedido.
internal fun OrderAmount(
    label: String,
    amount: Long,
    emphasized: Boolean = false,
    sign: String = ""
) {
    val color = if (emphasized) Ink else Muted
    val style = if (emphasized) {
        MaterialTheme.typography.titleMedium
    } else {
        MaterialTheme.typography.bodyMedium
    }

    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = color, style = style)
        Text(sign + formatCents(amount), color = color, style = style)
    }
}
