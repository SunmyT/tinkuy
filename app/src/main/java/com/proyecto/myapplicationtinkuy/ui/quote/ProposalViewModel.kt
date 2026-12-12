package com.proyecto.myapplicationtinkuy.ui.quote

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.proyecto.myapplicationtinkuy.model.order.parseSolesToCents
import com.proyecto.myapplicationtinkuy.model.order.newCommercialId
import com.proyecto.myapplicationtinkuy.model.quote.Proposal
import com.proyecto.myapplicationtinkuy.model.quote.MAX_PROPOSAL_CENTS
import com.proyecto.myapplicationtinkuy.model.quote.ProposalStatus
import com.proyecto.myapplicationtinkuy.model.quote.QuoteRequest
import java.util.UUID
import com.proyecto.myapplicationtinkuy.data.repository.ProposalNotDecidableException
import com.proyecto.myapplicationtinkuy.data.repository.ProposalAlreadyRespondedException
import com.proyecto.myapplicationtinkuy.data.repository.ProposalRepository
import com.proyecto.myapplicationtinkuy.data.repository.QuoteRepository
import java.time.LocalDate
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

// Convierte un importe guardado a céntimos para calcular totales sin perder precisión.
internal fun proposalPriceCents(price: String): Long? =
    parseSolesToCents(price)?.takeIf { it in 1..MAX_PROPOSAL_CENTS }

internal class ProposalViewModel(
    private val userId: String,
    private val proposals: ProposalRepository,
    private val quotes: QuoteRepository,
    private val acceptAndOrder: suspend (String, String) -> String,
    private val today: () -> LocalDate = { LocalDate.now(java.time.ZoneId.of("America/Lima")) }
) : ViewModel() {

    private val saving = MutableStateFlow(false)
    private val error = MutableStateFlow<String?>(null)
    private val createdOrderId = MutableStateFlow<String?>(null)

    val requests = quotes.observeRequests(userId)
    val sent = proposals.observeByProducer(userId)

    val state: StateFlow<ProposalUiState> = combine(
        proposals.observeByBuyer(userId),
        quotes.observeByOwner(userId),
        saving,
        error,
        createdOrderId
    ) { list, quoteList, isSaving, message, orderId ->
        val now = today()
        val acceptanceError = orderId?.let { currentOrderId ->
            list.firstOrNull { proposal ->
                UUID.nameUUIDFromBytes("$userId/PROPOSAL/${proposal.id}".toByteArray()).toString() == currentOrderId
            }?.syncError
        }
        val recoveryError = list.firstOrNull {
            it.buyerId == userId && it.status in setOf(ProposalStatus.PENDING, ProposalStatus.ACCEPTED) &&
                !it.syncError.isNullOrBlank()
        }?.syncError
        val quoteByRequest = quoteList.associateBy { it.requestId }
        ProposalUiState(
            isLoading = false,
            proposals = list.filter { candidate ->
                candidate.canBeDecidedOn(now) && list.none {
                    it.requestId == candidate.requestId && it.status == ProposalStatus.ACCEPTED
                }
            }.map { proposal ->
                val quote = quoteByRequest[proposal.requestId]
                ProposalItem(
                    proposal = proposal,
                    productId = quote?.productId,
                    title = quote?.title ?: "Producto solicitado",
                    producer = quote?.producer ?: "Productor",
                    quantity = quote?.quantity ?: 0
                )
            },
            isSaving = isSaving,
            error = message ?: acceptanceError ?: recoveryError,
            createdOrderId = orderId
        )
    }.catch {
        emit(ProposalUiState(isLoading = false, error = "No pudimos cargar las propuestas."))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProposalUiState())

    // Guarda la decisión de aceptar una propuesta vigente.
    fun accept(proposalId: String) {
        createdOrderId.value = null
        decide { acceptAndOrder(userId, proposalId) }
    }

    // Guarda el rechazo de una propuesta que todavía puede decidir el comprador.
    fun reject(proposalId: String) = decide {
        proposals.reject(userId, proposalId)
        null
    }

    // Envía los datos que el productor ingresó en el formulario de propuesta.
    fun send(request: QuoteRequest, priceCents: Long, originalPriceCents: Long, days: String, validUntil: String, details: String) = decide {
        require(priceCents in 1..MAX_PROPOSAL_CENTS) { "Precio inválido" }
        val duration = days.toIntOrNull() ?: error("Plazo inválido")
        val now = System.currentTimeMillis()
        proposals.create(userId, Proposal(
            newCommercialId(), request.id, request.buyerId, request.producerId,
            priceCents, Math.multiplyExact(priceCents, request.quantity.toLong()), duration, validUntil.trim(),
            ProposalStatus.PENDING, now, now, details = details.trim().takeIf { it.isNotEmpty() },
            originalUnitPriceCents = originalPriceCents
        ))
        null
    }

    // Limpia el identificador del pedido recién abierto para evitar navegar dos veces.
    fun consumeCreatedOrder() { createdOrderId.value = null }

    // Aplica la decisión del comprador si la propuesta todavía se puede responder.
    private fun decide(work: suspend () -> String?) {
        if (saving.value) return
        saving.value = true
        error.value = null
        viewModelScope.launch {
            try {
                createdOrderId.value = work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ProposalAlreadyRespondedException) {
                error.value = e.message
            } catch (e: ProposalNotDecidableException) {
                error.value = e.message
            } catch (e: Exception) {
                error.value = "No pudimos guardar tu respuesta. Inténtalo de nuevo."
            } finally {
                saving.value = false
            }
        }
    }
}
