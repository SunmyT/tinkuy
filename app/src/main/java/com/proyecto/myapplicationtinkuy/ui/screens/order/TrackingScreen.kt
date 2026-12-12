
package com.proyecto.myapplicationtinkuy.ui.order

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.proyecto.myapplicationtinkuy.AppIcon
import com.proyecto.myapplicationtinkuy.Screen
import com.proyecto.myapplicationtinkuy.TinkuyIcon
import com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct
import com.proyecto.myapplicationtinkuy.model.order.OrderEvent
import com.proyecto.myapplicationtinkuy.model.order.OrderSourceType
import com.proyecto.myapplicationtinkuy.model.order.OrderStatus
import com.proyecto.myapplicationtinkuy.model.order.ShopOrder
import com.proyecto.myapplicationtinkuy.model.order.comparePrices
import com.proyecto.myapplicationtinkuy.model.order.formatCents
import com.proyecto.myapplicationtinkuy.sync.SyncStatus
import com.proyecto.myapplicationtinkuy.ui.components.Header
import com.proyecto.myapplicationtinkuy.ui.components.OrderAmount
import com.proyecto.myapplicationtinkuy.ui.components.OrderBadge
import com.proyecto.myapplicationtinkuy.ui.components.OrderSection
import com.proyecto.myapplicationtinkuy.ui.components.OrderTimeline
import com.proyecto.myapplicationtinkuy.ui.components.Page
import com.proyecto.myapplicationtinkuy.ui.components.TrackingItem
import com.proyecto.myapplicationtinkuy.ui.theme.Line
import com.proyecto.myapplicationtinkuy.ui.theme.Muted
import com.proyecto.myapplicationtinkuy.ui.theme.TinkuyGreen

@Composable
// Muestra el estado del pedido, sus eventos y las acciones disponibles para el participante.
internal fun TrackingScreen(
    order: ShopOrder,
    go: (Screen) -> Unit,
    onBack: () -> Unit,
    events: List<OrderEvent> = emptyList(),
    eventsError: String? = null,
    actorId: String? = null,
    changeError: String? = null,
    producerView: Boolean = false,
    products: List<CatalogProduct> = emptyList(),
    reviews: com.proyecto.myapplicationtinkuy.data.remote.OrderReviewsRemote? = null,
    onTransition: (OrderStatus) -> Unit = {}
) = Page(Screen.Tracking, go) {
    val actions = actorId?.takeIf { order.syncStatus == SyncStatus.SYNCED }?.let { actor ->
        order.status.allowedNext.filter { order.status.canTransitionBy(it, actor, order.buyerId, order.producerId) }
    }.orEmpty()
    val canCancel = OrderStatus.CANCELED in actions
    var confirmCancellation by rememberSaveable(order.id, order.status, actorId) { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Header("Seguimiento", back = onBack)
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TrackingHeader(order, producerView)
            OrderSection {
                TrackingTitle("Estado del pedido")
                OrderTimeline(order.status, events, order.syncStatus)
                if (order.status == OrderStatus.DELIVERED && order.syncStatus in setOf(SyncStatus.SYNCED, SyncStatus.REMOTE_HISTORY)) {
                    Text(
                        if (producerView) "¡Entregaste el pedido correctamente!"
                        else "¡Tu pedido se entregó correctamente!",
                        color = TinkuyGreen,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
                eventsError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
            TrackingSummary(order, producerView, products)
            if (reviews != null && !producerView && actorId == order.buyerId && order.producerId != "unassigned" &&
                order.status == OrderStatus.DELIVERED && order.syncStatus in setOf(SyncStatus.SYNCED, SyncStatus.REMOTE_HISTORY)
            ) {
                com.proyecto.myapplicationtinkuy.ui.components.OrderReviewActions(order, reviews, products)
            }
            changeError?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            actions.filter { it != OrderStatus.CANCELED }.forEach { next ->
                Button(
                    onClick = { onTransition(next) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = TinkuyGreen)
                ) {
                    Text(when (next) {
                        OrderStatus.CONFIRMED -> "Confirmar pedido"
                        OrderStatus.IN_PRODUCTION -> "Iniciar producción"
                        OrderStatus.SHIPPED -> "Registrar envío"
                        OrderStatus.DELIVERED -> "Confirmar entrega"
                        else -> next.label
                    })
                }
            }

            if (canCancel) {
                val errorColor = MaterialTheme.colorScheme.error
                OutlinedButton(
                    onClick = { confirmCancellation = true },
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, errorColor),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = errorColor)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TinkuyIcon(AppIcon.Close, Modifier.size(18.dp))
                        Text("Cancelar pedido")
                    }
                }
            }
        }
    }

    if (canCancel && confirmCancellation) {
        AlertDialog(
            onDismissRequest = { confirmCancellation = false },
            title = { Text("¿Cancelar el pedido #${order.code}?") },
            text = { Text("El pedido quedará cancelado.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmCancellation = false
                        onTransition(OrderStatus.CANCELED)
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Cancelar pedido") }
            },
            dismissButton = {
                TextButton(onClick = { confirmCancellation = false }) { Text("Mantener pedido") }
            }
        )
    }
}

@Composable
// Muestra el encabezado del seguimiento con la referencia y el estado del pedido.
private fun TrackingHeader(order: ShopOrder, producerView: Boolean) = OrderSection {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        Surface(
            modifier = Modifier.size(48.dp),
            shape = RoundedCornerShape(12.dp),
            color = TinkuyGreen.copy(alpha = 0.12f)
        ) {
            Box(contentAlignment = Alignment.Center) {
                TinkuyIcon(AppIcon.Package, tint = TinkuyGreen)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "Pedido #${order.code}",
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(order.date.format(dateFormat), color = Muted, style = MaterialTheme.typography.bodySmall)
            if (order.syncStatus in setOf(SyncStatus.SYNCED, SyncStatus.REMOTE_HISTORY)) {
                OrderBadge(order.status)
            } else {
                Text(if (order.lastSyncError == null) "Pendiente de sincronizar" else "Requiere revisión",
                    color = Muted, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
    val message = when {
        order.syncStatus == SyncStatus.REMOTE_HISTORY -> "Pedido histórico de solo lectura."
        order.syncStatus != SyncStatus.SYNCED -> "Pedido guardado localmente. Pendiente de validación del servidor."
        !producerView -> order.status.detail
        else -> when (order.status) {
            OrderStatus.PENDING -> "Tienes un pedido por confirmar."
            OrderStatus.CONFIRMED -> "El pedido está confirmado y listo para pasar a producción."
            OrderStatus.IN_PRODUCTION -> "Estás preparando el pedido."
            OrderStatus.SHIPPED -> "El pedido está en camino al comprador."
            OrderStatus.DELIVERED -> "El comprador confirmó la entrega."
            OrderStatus.CANCELED -> "Este pedido fue cancelado."
        }
    }
    Text(message, color = Muted, style = MaterialTheme.typography.bodyMedium)
    order.lastSyncError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}

@Composable
// Muestra las líneas, los descuentos y el total histórico del pedido.
private fun TrackingSummary(order: ShopOrder, producerView: Boolean, products: List<CatalogProduct>) = OrderSection {
    TrackingTitle("Resumen del pedido")
    val proposalLine = order.items.singleOrNull()?.takeIf {
        order.sourceType == OrderSourceType.PROPOSAL && order.syncStatus != SyncStatus.REMOTE_HISTORY
    }
    val comparison = proposalLine?.let { comparePrices(it.originalUnitPriceCents, it.unitPriceCents, it.quantity) }
    order.items.forEach { item ->
        TrackingItem(item, comparison.takeIf { item === proposalLine }, products.firstOrNull { it.id == item.productId })
    }

    HorizontalDivider(color = Line)
    when {
        comparison == null || comparison.differenceCents == 0L -> OrderAmount("Subtotal", order.subtotalCents)
        else -> {
            OrderAmount("Subtotal original", comparison.originalSubtotalCents)
            if (comparison.differenceCents > 0) {
                OrderAmount("Descuento (${comparison.percentage})", comparison.differenceCents, sign = "− ")
            } else {
                OrderAmount("Incremento (${comparison.percentage})", -comparison.differenceCents, sign = "+ ")
            }
        }
    }
    if (order.shippingCents > 0) OrderAmount("Envío", order.shippingCents)

    OrderAmount("Total", order.totalCents, emphasized = true)
    if (comparison != null && comparison.differenceCents > 0) {
        val savings = "${formatCents(comparison.differenceCents)} (${comparison.percentage})"
        Surface(color = TinkuyGreen.copy(alpha = 0.10f), shape = RoundedCornerShape(10.dp)) {
            Text(
                if (producerView) "Descuento aplicado: $savings" else "¡Ahorraste $savings!",
                Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                color = TinkuyGreen, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
// Presenta el título de un bloque del seguimiento.
private fun TrackingTitle(title: String) {
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold)
}
