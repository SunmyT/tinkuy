package com.proyecto.myapplicationtinkuy.data.repository

import com.proyecto.myapplicationtinkuy.BuildConfig
import com.proyecto.myapplicationtinkuy.model.order.OrderEvent
import com.proyecto.myapplicationtinkuy.model.order.ShopOrder
import com.proyecto.myapplicationtinkuy.model.quote.Proposal
import com.proyecto.myapplicationtinkuy.model.quote.QuoteRequest
import com.proyecto.myapplicationtinkuy.model.quote.ProposalStatus
import com.proyecto.myapplicationtinkuy.sync.SyncStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

internal data class NotificationFeed(
    val requests: List<QuoteRequest>,
    val proposalsReceived: List<Proposal>,
    val proposalsAccepted: List<Proposal>,
    val events: List<Pair<ShopOrder, OrderEvent>>,
    val relatedRequests: Map<String, QuoteRequest>
)

internal class NotificationRepository(
    private val quotes: QuoteRepository,
    private val proposals: ProposalRepository,
    private val orders: OrderRepository
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    // Reúne las notificaciones de la cuenta según esté comprando o produciendo.
    fun observe(uid: String, producerMode: Boolean) = combine(
        quotes.observeRequests(uid),
        proposals.observeByBuyer(uid),
        proposals.observeByProducer(uid),
        orders.observeParticipantOrders(uid).flatMapLatest { rows ->
            val sources = rows.filter {
                (if (producerMode) it.producerId == uid else it.buyerId == uid) &&
                    (!BuildConfig.COMMERCIAL_SYNC_ENABLED || it.syncStatus != SyncStatus.PENDING_CREATE)
            }.map { order ->
                orders.observeParticipantEvents(uid, order.id).map { events ->
                    events.filter { it.orderId == order.id && (it.from != null || producerMode) }.map { order to it }
                }
            }
            if (sources.isEmpty()) flowOf(emptyList()) else combine(sources) { it.flatMap { events -> events } }
        }
    ) { requests, received, sent, events ->
        NotificationFeed(
            requests.filter { producerMode && it.producerId == uid && it.buyerId != uid }.distinctBy { it.id },
            received.filter { !producerMode && it.buyerId == uid && it.producerId != uid && !it.id.startsWith("sample-") }
                .distinctBy { it.id },
            sent.filter { producerMode && it.producerId == uid && it.status == ProposalStatus.ACCEPTED }.distinctBy { it.id },
            events.distinctBy { (order, event) -> order.id to event.id },
            requests.filter { it.buyerId == uid || it.producerId == uid }.associateBy { it.id }
        )
    }
}
