package com.proyecto.myapplicationtinkuy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.proyecto.myapplicationtinkuy.ui.order.OrderFilter
import com.proyecto.myapplicationtinkuy.data.MarketplaceRepositories
import com.proyecto.myapplicationtinkuy.data.repository.CartChangedException
import com.proyecto.myapplicationtinkuy.model.order.ShopOrder
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal enum class MarketplaceWrite { Favorite }

/**
 * Coordinates UI events and transient marketplace state.
 * Room and Firebase remain the sources of product and authentication data.
 */
internal class TinkuyController(
    historyState: MutableState<ArrayList<String>>,
    homeCategoryState: MutableState<Category>,
    catalogCategoryState: MutableState<Category>,
    homeQueryState: MutableState<String>,
    catalogQueryState: MutableState<String>,
    productState: MutableState<String>,
    orderFilterState: MutableState<OrderFilter>,
    selectedOrderState: MutableState<String>,
    private val repositories: MarketplaceRepositories,
    private val scope: CoroutineScope,
    private val currentOwner: () -> String?
) {
    var history by historyState
        private set
    var homeCategory by homeCategoryState
    var catalogCategory by catalogCategoryState
    var homeQuery by homeQueryState
    var catalogQuery by catalogQueryState
    var productId by productState
        private set
    var orderFilter by orderFilterState
    private var selectedOrderId by selectedOrderState
    private val writes = mutableStateMapOf<MarketplaceWrite, WriteState>()
    private val jobs = mutableMapOf<MarketplaceWrite, Job>()
    private var sessionGeneration = 0
    private var lastSavedOrder by mutableStateOf<Pair<String, ShopOrder>?>(null)

    val screen: Screen get() = Screen.valueOf(history.last())
    fun busy(write: MarketplaceWrite): Boolean = writes[write]?.busy == true
    fun error(write: MarketplaceWrite): String? = writes[write]?.error

    fun orders(savedOrders: List<ShopOrder>): List<ShopOrder> {
        val recent = lastSavedOrder?.takeIf { it.first == currentOwner() }?.second
        val local = if (recent != null && savedOrders.none { it.id == recent.id }) {
            listOf(recent) + savedOrders
        } else {
            savedOrders
        }
        return local
    }

    fun selectedOrder(orders: List<ShopOrder>): ShopOrder? = orders.firstOrNull { it.id == selectedOrderId }

    fun handledProposals(orders: List<ShopOrder>, dismissed: Set<String>): Set<String> =
        dismissed + orders.mapNotNull { order ->
            order.requestId?.takeIf { it.startsWith(PROPOSAL_PREFIX) }?.removePrefix(PROPOSAL_PREFIX)
        }

    fun navigate(destination: Screen) {
        if (destination == screen) return
        clearErrors()
        val isSessionBoundary = destination == Screen.Welcome ||
            (destination == Screen.Home && history.first() == Screen.Welcome.name)
        val previousIndex = history.indexOf(destination.name)
        history = when {
            isSessionBoundary -> arrayListOf(destination.name)
            previousIndex >= 0 -> ArrayList(history.take(previousIndex + 1))
            else -> ArrayList(history + destination.name)
        }
    }

    fun back() {
        if (history.size > 1) {
            clearErrors()
            history = ArrayList(history.dropLast(1))
        }
    }

    fun resetForModeChange() {
        history = arrayListOf(Screen.Profile.name)
        selectedOrderId = ""
        orderFilter = OrderFilter.All
        clearErrors()
    }

    fun openProduct(selected: com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct) {
        productId = selected.id
        navigate(Screen.Detail)
    }

    fun openOrder(order: ShopOrder) {
        selectedOrderId = order.id
        navigate(Screen.Tracking)
    }

    fun cartOrderSaved(order: ShopOrder) {
        val owner = currentOwner()?.takeIf { it == order.buyerId } ?: return
        lastSavedOrder = owner to order
        orderFilter = OrderFilter.All
        if (screen == Screen.Cart) navigate(Screen.OrderDone)
    }

    fun setFavorite(productId: String, selected: Boolean) {
        runWrite(MarketplaceWrite.Favorite, "No pudimos actualizar tus favoritos.") { ownerId ->
            repositories.buyer.setFavorite(ownerId, productId, selected)
        }
    }

    private fun <T> runWrite(
        write: MarketplaceWrite,
        failureMessage: String,
        onSaved: (String, T) -> Unit = { _, _ -> },
        work: suspend (String) -> T
    ) {
        if (busy(write)) return
        val ownerId = currentOwner()
        if (ownerId == null) {
            writes[write] = WriteState(error = "Inicia sesión para guardar los cambios.")
            return
        }
        val generation = sessionGeneration
        writes[write] = WriteState(busy = true)
        jobs[write] = scope.launch {
            fun isCurrentSession() = generation == sessionGeneration && currentOwner() == ownerId
            try {
                val saved = work(ownerId)
                if (isCurrentSession()) onSaved(ownerId, saved)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isCurrentSession()) {
                    val message = if (e is CartChangedException) e.message ?: failureMessage else failureMessage
                    writes[write] = WriteState(error = message)
                }
            } finally {
                if (isCurrentSession()) {
                    if (busy(write)) writes.remove(write)
                    jobs.remove(write)
                }
            }
        }
    }

    private fun clearErrors() {
        MarketplaceWrite.entries.filter { error(it) != null }.forEach { writes.remove(it) }
    }

    fun clearSession() {
        sessionGeneration++
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        writes.clear()
        lastSavedOrder = null
        selectedOrderId = ""
        orderFilter = OrderFilter.All
    }
}

private const val PROPOSAL_PREFIX = "sample-proposal:"

private data class WriteState(val busy: Boolean = false, val error: String? = null)

@Composable
internal fun rememberTinkuyController(
    ownerId: String?,
    repositories: MarketplaceRepositories,
    initialScreen: Screen
): TinkuyController {
    val currentOwner = rememberUpdatedState(ownerId)
    val scope = rememberCoroutineScope()
    val history = rememberSaveable {
        mutableStateOf(arrayListOf(initialScreen.name))
    }
    val homeCategory = rememberSaveable { mutableStateOf(Category.All) }
    val catalogCategory = rememberSaveable { mutableStateOf(Category.All) }
    val homeQuery = rememberSaveable { mutableStateOf("") }
    val catalogQuery = rememberSaveable { mutableStateOf("") }
    val product = rememberSaveable { mutableStateOf("") }
    val orderFilter = rememberSaveable { mutableStateOf(OrderFilter.All) }
    val selectedOrder = rememberSaveable { mutableStateOf("") }
    return remember(repositories, scope) {
        TinkuyController(
            history, homeCategory, catalogCategory, homeQuery, catalogQuery, product,
            orderFilter, selectedOrder, repositories,
            scope, { currentOwner.value }
        )
    }
}
