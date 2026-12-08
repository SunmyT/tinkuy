
package com.proyecto.myapplicationtinkuy.ui.order

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.proyecto.myapplicationtinkuy.Screen
import com.proyecto.myapplicationtinkuy.model.order.ShopOrder
import com.proyecto.myapplicationtinkuy.model.order.OrderEvent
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

@Composable
internal fun TrackingScreen(
    order: ShopOrder,
    go: (Screen) -> Unit,
    onBack: () -> Unit,
    events: List<OrderEvent> = emptyList(),
    eventsError: String? = null,
    actorId: String? = null,
    changeError: String? = null,
    onTransition: (com.proyecto.myapplicationtinkuy.model.order.OrderStatus) -> Unit = {}
) = Page(Screen.Tracking, go) {
    Column(Modifier.fillMaxSize()) {
        Header("Seguimiento", back = onBack)

        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            OrderSection {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            "Pedido #" + order.code,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )

                        Text(
                            order.date.format(dateFormat),
                            color = Muted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    if (order.syncStatus in setOf(SyncStatus.SYNCED, SyncStatus.REMOTE_HISTORY)) OrderBadge(order.status)
                    else Text(if (order.lastSyncError == null) "Pendiente de sincronizar" else "Requiere revisión")
                }

                Text(
                    when (order.syncStatus) {
                        SyncStatus.REMOTE_HISTORY -> "Pedido histórico de solo lectura."
                        SyncStatus.SYNCED -> order.status.detail
                        else -> "Pedido guardado localmente. Pendiente de validación del servidor."
                    },
                    color = Muted,
                    style = MaterialTheme.typography.bodyMedium
                )

                HorizontalDivider(color = Line)

                if (order.syncStatus == SyncStatus.SYNCED) OrderTimeline(order.status)
                eventsError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                order.lastSyncError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                changeError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (actorId != null && order.syncStatus == SyncStatus.SYNCED) {
                    order.status.allowedNext.filter {
                        order.status.canTransitionBy(it, actorId, order.buyerId, order.producerId)
                    }.forEach { next ->
                        androidx.compose.material3.TextButton(onClick = { onTransition(next) }) {
                            Text(when (next) {
                                com.proyecto.myapplicationtinkuy.model.order.OrderStatus.CANCELED -> "Cancelar pedido"
                                com.proyecto.myapplicationtinkuy.model.order.OrderStatus.CONFIRMED -> "Confirmar pedido"
                                com.proyecto.myapplicationtinkuy.model.order.OrderStatus.IN_PRODUCTION -> "Iniciar producción"
                                com.proyecto.myapplicationtinkuy.model.order.OrderStatus.SHIPPED -> "Registrar envío"
                                com.proyecto.myapplicationtinkuy.model.order.OrderStatus.DELIVERED -> "Confirmar entrega"
                                else -> next.label
                            })
                        }
                    }
                }
                events.forEach { event ->
                    val eventDate = java.time.Instant.ofEpochMilli(event.createdAt)
                        .atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                    val pending = order.syncStatus in setOf(SyncStatus.PENDING_CREATE, SyncStatus.PENDING_UPDATE) &&
                        event == events.lastOrNull()
                    val label = if (pending) "${event.to.label} (pendiente)" else event.to.label
                    Text("$label · ${eventDate.format(dateFormat)}", color = Muted)
                }
            }

            OrderSection {
                Text(
                    "Productos",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )

                order.items.forEach { item ->
                    TrackingItem(item)
                }

                HorizontalDivider(color = Line)

                OrderAmount("Subtotal", order.subtotalCents)

                if (order.shippingCents > 0) {
                    OrderAmount("Envío", order.shippingCents)
                }

                OrderAmount(
                    "Total",
                    order.totalCents,
                    emphasized = true
                )
            }
        }
    }
}
