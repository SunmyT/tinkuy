package com.proyecto.myapplicationtinkuy.ui.products

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.proyecto.myapplicationtinkuy.data.mapper.toCatalogProduct
import com.proyecto.myapplicationtinkuy.data.repository.ProductRepository
import com.proyecto.myapplicationtinkuy.model.catalog.ProductDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Lógica de las pantallas de catálogo. Las pantallas observan [uiState] y piden [retry];
 * no llaman al Dao ni al repositorio.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProductViewModel(
    private val repository: ProductRepository,
    private val replenishStock: (suspend (String, String, String, Int) -> Unit)? = null
) : ViewModel() {
    private val attempt = MutableStateFlow(0)

    val categories = repository.observeCategories()

    // Observa los productos cuyo propietario es la cuenta indicada.
    fun productsOwnedBy(uid: String) = repository.observeAll().map { items ->
        items.filter { it.ownerId == uid && it.syncStatus != "RETIRED" }.map { it.toCatalogProduct() }
    }

    val uiState: StateFlow<ProductUiState> = attempt
        .flatMapLatest { load() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProductUiState.Loading)

    // Reintenta la lectura de datos que usa la pantalla.
    fun retry() {
        attempt.value += 1
    }

    private val _actionError = MutableStateFlow<String?>(null)

    /** Error de la última acción de crear, editar o desactivar; null si salió bien. */
    val actionError: StateFlow<String?> = _actionError

    // Quita el error de la última gestión de productos.
    fun clearActionError() {
        _actionError.value = null
    }

    // Crea un producto o edita el existente y devuelve su identificador al formulario.
    fun save(draft: ProductDraft, id: String? = null, onSaved: (String) -> Unit = {}) = run {
        val saved = if (id == null) repository.create(draft) else id.also { repository.update(it, draft) }
        onSaved(saved)
    }

    // Cambia la visibilidad del producto sin modificar su stock.
    fun setActive(id: String, ownerId: String, active: Boolean) = run { repository.setActive(id, ownerId, active) }

    val canReplenish = replenishStock != null
    private val _replenishing = MutableStateFlow(false)
    val replenishing: StateFlow<Boolean> = _replenishing

    // Repone unidades del producto sin aplicar dos veces la misma operación.
    fun replenish(uid: String, id: String, operation: String, quantity: Int, onSaved: () -> Unit) {
        val replenish = replenishStock ?: return
        if (_replenishing.value) return
        _replenishing.value = true
        run {
            try {
                replenish(uid, id, operation, quantity)
                onSaved()
            } finally {
                _replenishing.value = false
            }
        }
    }

    // Ejecuta una gestión del catálogo y guarda el error si no se puede completar.
    private fun run(block: suspend () -> Unit) {
        _actionError.value = null
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalArgumentException) {
                _actionError.value = e.message
            } catch (e: Exception) {
                _actionError.value = ACTION_ERROR
            }
        }
    }

    // Carga los datos necesarios y actualiza el estado que observa la pantalla.
    private fun load(): Flow<ProductUiState> = flow {
        emit(ProductUiState.Loading)
        emitAll(
            repository.observeActive()
                .map<_, ProductUiState> { items ->
                    if (items.isEmpty()) ProductUiState.Empty
                    else ProductUiState.Content(items.map { it.toCatalogProduct() })
                }
                .catch { emit(ProductUiState.Error(LOAD_ERROR)) }
        )
    }

    private companion object {
        const val ACTION_ERROR = "No pudimos guardar el cambio. Inténtalo de nuevo."
        const val LOAD_ERROR = "No pudimos cargar el catálogo. Inténtalo de nuevo."
    }
}
