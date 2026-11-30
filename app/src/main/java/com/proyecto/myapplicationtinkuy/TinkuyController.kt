package com.proyecto.myapplicationtinkuy

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.proyecto.myapplicationtinkuy.model.buyer.BuyerProfile
import com.proyecto.myapplicationtinkuy.model.order.ShopOrder
import com.proyecto.myapplicationtinkuy.model.order.ShopOrderItem
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal enum class MarketplaceWrite { Cart, Order, Quote, Profile, Favorite, Proposal }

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
    productState: MutableState<Product>,
    orderFilterState: MutableState<OrderFilter>,
    selectedOrderState: MutableIntState,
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
    var product by productState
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
    private val cartBusy get() = busy(MarketplaceWrite.Cart) || busy(MarketplaceWrite.Order)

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

    fun openProduct(selected: Product) {
        product = selected
        navigate(Screen.Detail)
    }

    fun changeQuantity(item: Product, delta: Int) {
        updateCart(item, delta)
    }

    fun addToCart(item: Product) {
        updateCart(item, 1) {
            if (screen == Screen.Detail && product == item) navigate(Screen.Cart)
        }
    }

    private fun updateCart(item: Product, delta: Int, onSaved: () -> Unit = {}) {
        if (cartBusy) return
        writes.remove(MarketplaceWrite.Order)
        runWrite(
            MarketplaceWrite.Cart,
            "No pudimos actualizar el carrito. Inténtalo de nuevo.",
            work = { ownerId -> repositories.cart.changeQuantity(ownerId, item, delta) },
            onSaved = { _, _ -> onSaved() }
        )
    }

    fun openOrder(order: ShopOrder) {
        selectedOrderId = order.id
        navigate(Screen.Tracking)
    }

    private fun recordOrder(ownerId: String, order: ShopOrder) {
        lastSavedOrder = ownerId to order
        orderFilter = OrderFilter.All
    }

    fun confirmCart(checkoutId: String) {
        if (cartBusy) return
        writes.remove(MarketplaceWrite.Cart)
        runWrite(
            MarketplaceWrite.Order,
            "No pudimos confirmar el carrito. Revisa los productos e inténtalo de nuevo.",
            work = { ownerId -> repositories.cart.checkout(ownerId, checkoutId) },
            onSaved = { ownerId, order ->
                recordOrder(ownerId, order)
                if (screen == Screen.Cart) navigate(Screen.OrderDone)
            }
        )
    }

    fun acceptProposal(item: ShopOrderItem) {
        runWrite(
            MarketplaceWrite.Proposal,
            "No pudimos guardar el pedido de la propuesta.",
            work = { ownerId ->
                repositories.orders.createPending(ownerId, PROPOSAL_PREFIX + item.product.name, listOf(item))
            },
            onSaved = { ownerId, order ->
                recordOrder(ownerId, order)
                if (screen == Screen.Proposals) openOrder(order)
            }
        )
    }

    fun rejectProposal(item: ShopOrderItem) {
        runWrite(MarketplaceWrite.Proposal, "No pudimos guardar el descarte.") { ownerId ->
            repositories.buyer.dismissProposal(ownerId, item.product.name)
        }
    }

    fun saveQuote(requestId: String, quantity: Int, note: String) {
        val selected = product
        runWrite(
            MarketplaceWrite.Quote,
            "No pudimos guardar la solicitud. Inténtalo de nuevo.",
            work = { ownerId -> repositories.quotes.save(ownerId, requestId, selected, quantity, note) },
            onSaved = { _, _ ->
                if (screen == Screen.Quote && product == selected) navigate(Screen.QuoteDone)
            }
        )
    }

    fun saveProfile(profile: BuyerProfile) {
        runWrite(MarketplaceWrite.Profile, "No pudimos guardar tus datos.") { ownerId ->
            repositories.buyer.saveProfile(ownerId, profile)
        }
    }

    fun setFavorite(product: Product, selected: Boolean) {
        runWrite(MarketplaceWrite.Favorite, "No pudimos actualizar tus favoritos.") { ownerId ->
            repositories.buyer.setFavorite(ownerId, product.name, selected)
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
        selectedOrderId = 0
        orderFilter = OrderFilter.All
    }
}

private const val PROPOSAL_PREFIX = "sample-proposal:"

private data class WriteState(val busy: Boolean = false, val error: String? = null)

@Composable
internal fun rememberTinkuyController(ownerId: String?, repositories: MarketplaceRepositories): TinkuyController {
    val currentOwner = rememberUpdatedState(ownerId)
    val scope = rememberCoroutineScope()
    val history = rememberSaveable {
        mutableStateOf(arrayListOf(if (ownerId != null) Screen.Home.name else Screen.Welcome.name))
    }
    val homeCategory = rememberSaveable { mutableStateOf(Category.All) }
    val catalogCategory = rememberSaveable { mutableStateOf(Category.All) }
    val homeQuery = rememberSaveable { mutableStateOf("") }
    val catalogQuery = rememberSaveable { mutableStateOf("") }
    val product = rememberSaveable { mutableStateOf(Product.Alpaca) }
    val orderFilter = rememberSaveable { mutableStateOf(OrderFilter.All) }
    val selectedOrder = rememberSaveable { mutableIntStateOf(0) }
    return remember(repositories, scope) {
        TinkuyController(
            history, homeCategory, catalogCategory, homeQuery, catalogQuery, product,
            orderFilter, selectedOrder, repositories,
            scope, { currentOwner.value }
        )
    }
}
