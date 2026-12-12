package com.proyecto.myapplicationtinkuy.ui.quote

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.proyecto.myapplicationtinkuy.Screen
import com.proyecto.myapplicationtinkuy.data.MarketplaceRepositories
import com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct
import com.proyecto.myapplicationtinkuy.model.order.OrderSourceType
import com.proyecto.myapplicationtinkuy.model.order.ShopOrder
import com.proyecto.myapplicationtinkuy.model.quote.ProposalStatus
import com.proyecto.myapplicationtinkuy.model.quote.ShopQuote
import com.proyecto.myapplicationtinkuy.model.quote.blocksNewProposal
import com.proyecto.myapplicationtinkuy.ui.components.Header
import com.proyecto.myapplicationtinkuy.ui.components.Page
import com.proyecto.myapplicationtinkuy.ui.theme.TinkuyGreen
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

@Composable
// Abre el pedido, la solicitud o la propuesta a la que pertenece una notificación.
internal fun NotificationRecordRoute(
    screen: Screen,
    id: String,
    uid: String,
    producerMode: Boolean,
    repositories: MarketplaceRepositories,
    products: Map<String, CatalogProduct>,
    orders: List<ShopOrder>,
    openOrder: (ShopOrder) -> Unit,
    dismissed: Set<String>,
    ownerQuotes: List<ShopQuote>,
    go: (Screen) -> Unit,
    back: () -> Unit
) = Page(screen, go, bottom = false) {
    val isRequest = screen == Screen.NotificationRequest
    val today = LocalDate.now(ZoneId.of("America/Lima"))
    val vm = proposalViewModel(uid, producerMode, repositories)
    val state by vm.state.collectAsStateWithLifecycle()
    val proposalOrders = if (isRequest) emptyList() else orders.filter {
        it.sourceType == OrderSourceType.PROPOSAL && it.sourceId == id
    }
    if (!isRequest && !producerMode) {
        OpenCreatedProposalOrder(state.createdOrderId, proposalOrders, vm, openOrder)
    }

    val observeRequests = remember(uid, producerMode, vm) {
        vm.requests.map { rows ->
            Result.success(rows.filter { if (producerMode) it.producerId == uid else it.buyerId == uid })
        }.catch { emit(Result.failure(it)) }
    }
    val requests by observeRequests.collectAsStateWithLifecycle(initialValue = null)
    val observeProposals = remember(uid, producerMode, vm, repositories) {
        val source = if (producerMode) vm.sent else repositories.proposals.observeByBuyer(uid)
        source.map { rows ->
            Result.success(rows.filter { if (producerMode) it.producerId == uid else it.buyerId == uid })
        }.catch { emit(Result.failure(it)) }
    }
    val proposals by observeProposals.collectAsStateWithLifecycle(initialValue = null)

    Column(Modifier.fillMaxSize()) {
        Header(
            if (isRequest) "Detalle de solicitud" else if (producerMode) "Detalle de propuesta enviada"
            else "Detalle de propuesta recibida",
            back = back
        )
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (isRequest) {
                val request = requests?.getOrNull()?.find { it.id == id && (!producerMode || it.buyerId != uid) }
                when {
                    requests == null -> Text("Cargando solicitud…")
                    requests?.isFailure == true -> Text("No pudimos cargar la solicitud.")
                    request == null -> Text("Solicitud no disponible.")
                    else -> {
                        val product = products[request.productId]?.takeIf { it.ownerId == request.producerId }
                        val quote = ownerQuotes.firstOrNull { it.requestId == id && it.productId == request.productId }
                            .takeIf { request.buyerId == uid }
                        val sent = proposals?.getOrNull()
                        val response = sent?.firstOrNull { it.requestId == id && it.blocksNewProposal(today) }
                        val canReply = producerMode && request.isOpenForProposals && sent != null && response == null
                        var showForm by rememberSaveable(uid, id) { mutableStateOf(false) }
                        QuoteDetailHeader(
                            "Solicitud #${request.id.take(8).uppercase()}", request.createdAt, requestStatusLabel(request.status),
                            highlighted = request.isOpenForProposals,
                            note = when {
                                producerMode && response?.syncStatus == "PENDING_CREATE" ->
                                    "Respuesta pendiente de sincronización"
                                producerMode && proposals?.isFailure == true -> "No pudimos cargar las respuestas."
                                else -> null
                            }
                        )
                        QuoteProductCard(product, quote, request.quantity)
                        RequestNotesCard(request.details)
                        if (canReply) {
                            Button(
                                onClick = { showForm = true }, enabled = !state.isSaving, modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = TinkuyGreen)
                            ) { Text("Enviar propuesta") }
                        }
                        if (showForm) {
                            PrepareProposalDialog(
                                request, product, today, canReply && !state.isSaving,
                                onClose = { showForm = false },
                                onSubmit = { price, original, days, until, details ->
                                    vm.send(request, price, original, days, until, details)
                                    showForm = false
                                }
                            )
                        }
                    }
                }
            } else {
                val proposal = proposals?.getOrNull()?.find { it.id == id && !it.id.startsWith("sample-") }
                when {
                    proposals == null -> Text("Cargando propuesta…")
                    proposals?.isFailure == true -> Text("No pudimos cargar la propuesta.")
                    proposal == null -> Text("Propuesta no disponible.")
                    else -> {
                        val request = requests?.getOrNull()?.find {
                            it.id == proposal.requestId && it.buyerId == proposal.buyerId &&
                                it.producerId == proposal.producerId
                        }
                        val quote = ownerQuotes.firstOrNull {
                            it.requestId == proposal.requestId && (request == null || it.productId == request.productId)
                        }.takeIf { proposal.buyerId == uid }
                        val product = (request?.productId ?: quote?.productId)?.let(products::get)
                            ?.takeIf { it.ownerId == proposal.producerId }
                        val quantity = request?.quantity ?: quote?.quantity
                        val decision = state.proposals.firstOrNull { it.proposal == proposal }
                        val isCurrent = runCatching { proposal.canBeDecidedOn(today) }.getOrDefault(false)
                        val expired = proposal.status == ProposalStatus.PENDING &&
                            runCatching { LocalDate.parse(proposal.validUntil).isBefore(today) }.getOrDefault(false)
                        val rejected = proposal.syncStatus == "CREATE_REJECTED"
                        val canDecide = !producerMode && proposal.producerId != uid && request?.isOpenForProposals == true &&
                            decision != null && isCurrent && !rejected && proposal.id !in dismissed && decision.productId !in dismissed

                        QuoteDetailHeader(
                            "Propuesta #${proposal.id.take(8).uppercase()}", proposal.createdAt,
                            when {
                                rejected -> "Envío rechazado"
                                expired -> "Vencida"
                                else -> proposalStatusLabel(proposal.status)
                            },
                            highlighted = (isCurrent && !rejected) || proposal.status == ProposalStatus.ACCEPTED,
                            note = when (proposal.syncStatus) {
                                "SYNCED" -> null
                                "REMOTE_HISTORY" -> "Registro histórico"
                                "CREATE_REJECTED" -> proposal.syncError ?: "No se pudo enviar la propuesta"
                                else -> "Guardada · pendiente de sincronización"
                            }
                        )
                        QuoteProductCard(product, quote, quantity)
                        ProposalPriceCard(proposal, quantity, producerMode, canDecide)
                        ProposalConditionsCard(proposal, request?.details ?: quote?.note)
                        if (canDecide) {
                            ProposalDetailActions(!state.isSaving, { vm.accept(id) }, { vm.reject(id) })
                        }
                        if (proposal.status == ProposalStatus.ACCEPTED) {
                            proposalOrders.firstOrNull {
                                it.buyerId == proposal.buyerId && it.producerId == proposal.producerId
                            }?.let { order ->
                                OutlinedButton(onClick = { openOrder(order) }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Ver pedido")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
