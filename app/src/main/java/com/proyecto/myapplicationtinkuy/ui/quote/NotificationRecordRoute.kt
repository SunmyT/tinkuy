package com.proyecto.myapplicationtinkuy.ui.quote

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.proyecto.myapplicationtinkuy.Screen
import com.proyecto.myapplicationtinkuy.data.MarketplaceRepositories
import com.proyecto.myapplicationtinkuy.ui.components.CommerceCard
import com.proyecto.myapplicationtinkuy.ui.components.Header
import com.proyecto.myapplicationtinkuy.ui.components.Page
import com.proyecto.myapplicationtinkuy.ui.components.commerceDate
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

@Composable
internal fun NotificationRecordRoute(
    screen: Screen,
    id: String,
    uid: String,
    producerMode: Boolean,
    repositories: MarketplaceRepositories,
    productNames: Map<String, String>,
    go: (Screen) -> Unit,
    back: () -> Unit
) = Page(screen, go, bottom = false) {
    val isRequest = screen == Screen.NotificationRequest
    val observeRequests = remember(uid, producerMode, repositories) {
        repositories.quotes.observeRequests(uid).map { rows ->
            Result.success(rows.filter { if (producerMode) it.producerId == uid else it.buyerId == uid })
        }.catch { emit(Result.failure(it)) }
    }
    val requests by observeRequests.collectAsStateWithLifecycle(initialValue = null)

    Column {
        Header(
            if (isRequest) "Detalle de solicitud" else if (producerMode) "Detalle de propuesta enviada"
            else "Detalle de propuesta recibida",
            back = back
        )
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
            if (isRequest) {
                val request = requests?.getOrNull()?.find { it.id == id }
                when {
                    requests == null -> Text("Cargando solicitud…")
                    requests?.isFailure == true -> Text("No pudimos cargar la solicitud.")
                    request == null || !producerMode -> Text("Solicitud no disponible.")
                    else -> CommerceCard {
                        Text(productNames[request.productId] ?: "Producto solicitado",
                            style = MaterialTheme.typography.titleLarge)
                        Text("Solicitud #${request.id.take(8)}")
                        Text("Cantidad: ${request.quantity}")
                        Text(requestStatusLabel(request.status))
                        Text(commerceDate(request.createdAt))
                        if (request.details.isNotBlank()) Text(request.details)
                    }
                }
            } else {
                val observeProposals = remember(uid, producerMode, repositories) {
                    val source = if (producerMode) repositories.proposals.observeByProducer(uid)
                        else repositories.proposals.observeByBuyer(uid)
                    source.map { rows ->
                        Result.success(rows.filter { if (producerMode) it.producerId == uid else it.buyerId == uid })
                    }.catch { emit(Result.failure(it)) }
                }
                val proposals by observeProposals.collectAsStateWithLifecycle(initialValue = null)
                val proposal = proposals?.getOrNull()?.find { it.id == id && !it.id.startsWith("sample-") }
                when {
                    proposals == null -> Text("Cargando propuesta…")
                    proposals?.isFailure == true -> Text("No pudimos cargar la propuesta.")
                    proposal == null -> Text("Propuesta no disponible.")
                    else -> CommerceCard {
                        val request = requests?.getOrNull()?.find {
                            it.id == proposal.requestId && it.buyerId == proposal.buyerId &&
                                it.producerId == proposal.producerId
                        }
                        Text(request?.let { productNames[it.productId] } ?: "Propuesta comercial",
                            style = MaterialTheme.typography.titleLarge)
                        Text("Propuesta #${proposal.id.take(8)}")
                        ProposalSummary(proposal, request)
                        Text(commerceDate(proposal.createdAt))
                    }
                }
            }
        }
    }
}
