package com.proyecto.myapplicationtinkuy.ui.quote

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.proyecto.myapplicationtinkuy.Product
import com.proyecto.myapplicationtinkuy.data.repository.OrderCreator
import com.proyecto.myapplicationtinkuy.data.repository.ProposalNotDecidableException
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

internal class ProposalViewModel(
    private val userId: String,
    private val proposals: ProposalRepository,
    private val quotes: QuoteRepository,
    private val orders: OrderCreator,
    private val seedSamples: suspend (String) -> Unit = {},
    private val today: () -> LocalDate = { LocalDate.now() }
) : ViewModel() {

    private val saving = MutableStateFlow(false)
    private val error = MutableStateFlow<String?>(null)
    private val createdOrderId = MutableStateFlow<String?>(null)

    val state: StateFlow<ProposalUiState> = combine(
        proposals.observeByBuyer(userId),
        quotes.observeByOwner(userId),
        saving,
        error,
        createdOrderId
    ) { list, quoteList, isSaving, message, orderId ->
        val now = today()
        val quoteByRequest = quoteList.associateBy { it.requestId }
        ProposalUiState(
            isLoading = false,
            proposals = list.filter { it.canBeDecidedOn(now) }.map { proposal ->
                val quote = quoteByRequest[proposal.requestId]
                ProposalItem(
                    proposal = proposal,
                    product = Product.entries.firstOrNull { it.name == quote?.productId },
                    title = quote?.title ?: "Producto solicitado",
                    producer = quote?.producer ?: "Productor",
                    quantity = quote?.quantity ?: 0
                )
            },
            isSaving = isSaving,
            error = message,
            createdOrderId = orderId
        )
    }.catch {
        emit(ProposalUiState(isLoading = false, error = "No pudimos cargar las propuestas."))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProposalUiState())

    fun accept(proposalId: String) = decide {
        val accepted = proposals.accept(userId, proposalId)
        orders.createFromProposal(userId, accepted)
    }

    fun reject(proposalId: String) = decide {
        proposals.reject(userId, proposalId)
        null
    }

    /** TEMPORAL: solo para probar sin el lado del productor. */
    fun loadSamples() = decide {
        seedSamples(userId)
        null
    }

    fun consumeCreatedOrder() { createdOrderId.value = null }

    private fun decide(work: suspend () -> String?) {
        if (saving.value) return
        saving.value = true
        error.value = null
        viewModelScope.launch {
            try {
                createdOrderId.value = work()
            } catch (e: CancellationException) {
                throw e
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