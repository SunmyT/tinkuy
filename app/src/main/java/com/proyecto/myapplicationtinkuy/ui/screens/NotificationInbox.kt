package com.proyecto.myapplicationtinkuy.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.proyecto.myapplicationtinkuy.Screen
import com.proyecto.myapplicationtinkuy.data.MarketplaceRepositories
import com.proyecto.myapplicationtinkuy.data.repository.NotificationFeed
import com.proyecto.myapplicationtinkuy.data.repository.NotificationRepository
import com.proyecto.myapplicationtinkuy.ui.components.CommerceCard
import com.proyecto.myapplicationtinkuy.ui.components.Header
import com.proyecto.myapplicationtinkuy.ui.components.Page
import com.proyecto.myapplicationtinkuy.ui.components.commerceDate
import com.proyecto.myapplicationtinkuy.ui.order.label
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flow

private class NotificationViewModel(uid: String, producerMode: Boolean, repository: NotificationRepository) : ViewModel() {
    val feed = repository.observe(uid, producerMode).map { Result.success(it) }.catch { emit(Result.failure(it)) }
}

private data class InboxItem(
    val key: String,
    val title: String,
    val caption: String,
    val timestamp: Long,
    val destination: Screen,
    val recordId: String
)

@Composable
// Muestra las notificaciones comerciales de la cuenta actual.
internal fun NotificationInbox(
    uid: String,
    producerMode: Boolean,
    repositories: MarketplaceRepositories,
    productNames: Map<String, String>,
    go: (Screen) -> Unit,
    back: () -> Unit,
    openRecord: (Screen, String) -> Unit
) {
    val factory = remember(uid, producerMode, repositories) {
        viewModelFactory {
            initializer {
                NotificationViewModel(uid, producerMode, NotificationRepository(repositories.quotes, repositories.proposals, repositories.orders))
            }
        }
    }
    val vm: NotificationViewModel = viewModel(key = "inbox-$uid-$producerMode", factory = factory)
    var attempt by remember { mutableStateOf(0) }
    val source = remember(vm, attempt) {
        flow {
            emit(null)
            vm.feed.collect { emit(it) }
        }
    }
    val state by source.collectAsStateWithLifecycle(initialValue = null)
    val feed = state?.getOrNull()
    val entries = remember(feed, productNames) { feed?.entries(productNames).orEmpty() }

    Page(Screen.NotificationInbox, go) {
        Column {
            Header("Notificaciones", back = back)
            when {
                state == null -> Text("Cargando notificaciones…", Modifier.padding(24.dp))
                state?.isFailure == true -> Column(Modifier.padding(24.dp)) {
                    Text("No pudimos cargar las notificaciones.")
                    TextButton(onClick = { attempt++ }) { Text("Reintentar") }
                }
                entries.isEmpty() -> Text("Aún no tienes notificaciones.", Modifier.padding(24.dp))
                else -> LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(entries, key = { it.key }) { item ->
                        CommerceCard {
                            Text(item.title, style = MaterialTheme.typography.titleMedium)
                            Text(item.caption)
                            Text(commerceDate(item.timestamp), style = MaterialTheme.typography.labelMedium)
                            TextButton(onClick = { openRecord(item.destination, item.recordId) }) { Text("Ver detalle") }
                        }
                    }
                }
            }
        }
    }
}

// Reúne las notificaciones que pertenecen a la cuenta y al modo activo.
private fun NotificationFeed.entries(productNames: Map<String, String>): List<InboxItem> = buildList {
    requests.forEach { request ->
        add(InboxItem(
            "request:${request.id}", "Nueva solicitud recibida",
            productNames[request.productId] ?: "Solicitud #${request.id.take(8)}",
            request.createdAt,
            Screen.NotificationRequest, request.id
        ))
    }
    listOf(false to proposalsReceived, true to proposalsAccepted).forEach { (accepted, proposals) ->
        proposals.forEach { proposal ->
            val request = relatedRequests[proposal.requestId]
            add(InboxItem(
                "proposal:$accepted:${proposal.id}",
                if (accepted) "Propuesta aceptada" else "Nueva propuesta recibida",
                request?.let { productNames[it.productId] } ?: "Propuesta #${proposal.id.take(8)}",
                if (accepted) proposal.updatedAt else proposal.createdAt,
                Screen.NotificationProposal, proposal.id
            ))
        }
    }
    events.forEach { (order, event) ->
        add(InboxItem(
            "event:${order.id}:${event.id}", "Pedido · ${event.to.label}",
            "Pedido #${order.id.take(8).uppercase()}", event.createdAt, Screen.Tracking, order.id
        ))
    }
}.sortedByDescending { it.timestamp }
