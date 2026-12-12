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

// Coordina la navegación y los estados temporales de pantalla. Los datos se leen de Room y Firebase.
internal class TinkuyController(
    historyState: MutableState<ArrayList<String>>,
    homeCategoryState: MutableState<Category>,
    catalogCategoryState: MutableState<Category>,
    homeQueryState: MutableState<String>,
    catalogQueryState: MutableState<String>,
    orderFilterState: MutableState<OrderFilter>,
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
    var orderFilter by orderFilterState
    private val writes = mutableStateMapOf<MarketplaceWrite, WriteState>()
    private val jobs = mutableMapOf<MarketplaceWrite, Job>()
    private var sessionGeneration = 0
    private var lastSavedOrder by mutableStateOf<Pair<String, ShopOrder>?>(null)

    val screen: Screen get() = Screen.valueOf(history.last().substringBefore(':'))
    val routeId: String get() = history.last().substringAfter(':', "")
    val productId: String get() = history.asReversed()
        .firstOrNull { it.startsWith("Detail:") }?.substringAfter(':').orEmpty()
    // Comprueba si la acción indicada todavía se está ejecutando.
    fun busy(write: MarketplaceWrite): Boolean = writes[write]?.busy == true
    // Devuelve el error que corresponde a la acción solicitada.
    fun error(write: MarketplaceWrite): String? = writes[write]?.error

    // Combina los pedidos guardados con los cambios todavía pendientes de mostrar.
    fun orders(savedOrders: List<ShopOrder>): List<ShopOrder> {
        val recent = lastSavedOrder?.takeIf { it.first == currentOwner() }?.second
        val local = if (recent != null && savedOrders.none { it.id == recent.id }) {
            listOf(recent) + savedOrders
        } else {
            savedOrders
        }
        return local
    }

    // Busca el pedido que corresponde a la ruta de seguimiento actual.
    fun selectedOrder(orders: List<ShopOrder>): ShopOrder? = orders.firstOrNull { it.id == routeId }

    // Abre la pantalla indicada y conserva su origen para poder regresar.
    fun navigate(destination: Screen, id: String = "") {
        val entry = if (id.isEmpty()) destination.name else "${destination.name}:$id"
        if (entry == history.last()) return
        if (screen == Screen.QuoteDone || screen == Screen.OrderDone) back()
        clearErrors()
        if (destination == Screen.Orders) orderFilter = OrderFilter.All
        val isSessionBoundary = destination == Screen.Welcome ||
            (destination == Screen.Home && history.first() == Screen.Welcome.name)
        val previousIndex = history.indexOf(entry)
        history = when {
            isSessionBoundary -> arrayListOf(entry)
            previousIndex >= 0 -> ArrayList(history.take(previousIndex + 1))
            else -> ArrayList(history + entry)
        }
    }

    // Vuelve a la pantalla anterior conservando el origen de la navegación.
    fun back() {
        if (history.size > 1) {
            clearErrors()
            history = ArrayList(history.dropLast(1))
        }
    }

    // Restablece la navegación al pasar del modo comprador al modo productor o viceversa.
    fun resetForModeChange() {
        history = arrayListOf(Screen.Home.name, Screen.Profile.name)
        orderFilter = OrderFilter.All
        clearErrors()
    }

    // Abre la ficha del producto seleccionado y conserva la pantalla de origen.
    fun openProduct(selected: com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct) {
        navigate(Screen.Detail, selected.id)
    }

    // Abre el seguimiento del pedido seleccionado.
    fun openOrder(order: ShopOrder) {
        navigate(Screen.Tracking, order.id)
    }

    // Abre el resultado de un pedido generado desde el carrito.
    fun cartOrderSaved(order: ShopOrder) {
        val owner = currentOwner()?.takeIf { it == order.buyerId } ?: return
        lastSavedOrder = owner to order
        orderFilter = OrderFilter.All
        if (screen == Screen.Cart) complete(Screen.OrderDone)
    }

    // Cierra el flujo actual y navega a su resultado conservando el regreso.
    fun complete(destination: Screen, id: String = "") {
        clearErrors()
        val entry = if (id.isEmpty()) destination.name else "${destination.name}:$id"
        history = ArrayList(history.dropLast(1) + entry)
    }

    // Agrega o quita el producto de los favoritos de la cuenta actual.
    fun setFavorite(productId: String, selected: Boolean) {
        runWrite(MarketplaceWrite.Favorite, "No pudimos actualizar tus favoritos.") { ownerId ->
            repositories.buyer.setFavorite(ownerId, productId, selected)
        }
    }

    // Ejecuta una escritura y controla su estado de carga y error.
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
            // Comprueba que la cuenta autenticada sigue siendo la indicada.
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

    // Limpia los errores mostrados para que el usuario pueda reintentar.
    private fun clearErrors() {
        MarketplaceWrite.entries.filter { error(it) != null }.forEach { writes.remove(it) }
    }

    // Limpia la navegación y las acciones pendientes al cambiar de cuenta.
    fun clearSession() {
        sessionGeneration++
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        writes.clear()
        lastSavedOrder = null
        orderFilter = OrderFilter.All
    }
}

private data class WriteState(val busy: Boolean = false, val error: String? = null)

@Composable
// Conserva el controlador de navegación asociado a la sesión actual.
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
    val orderFilter = rememberSaveable { mutableStateOf(OrderFilter.All) }
    return remember(repositories, scope) {
        TinkuyController(
            history, homeCategory, catalogCategory, homeQuery, catalogQuery,
            orderFilter, repositories,
            scope, { currentOwner.value }
        )
    }
}
