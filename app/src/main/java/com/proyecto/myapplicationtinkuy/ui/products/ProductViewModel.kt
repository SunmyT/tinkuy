package com.proyecto.myapplicationtinkuy.ui.products

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.proyecto.myapplicationtinkuy.data.mapper.toCatalogProduct
import com.proyecto.myapplicationtinkuy.data.repository.ProductRepository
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

/**
 * Lógica de las pantallas de catálogo. Las pantallas observan [uiState] y piden [retry];
 * no llaman al Dao ni al repositorio.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProductViewModel(private val repository: ProductRepository) : ViewModel() {
    private val attempt = MutableStateFlow(0)

    val uiState: StateFlow<ProductUiState> = attempt
        .flatMapLatest { load() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProductUiState.Loading)

    /** Vuelve a preparar y leer el catálogo después de un error. */
    fun retry() {
        attempt.value += 1
    }

    private fun load(): Flow<ProductUiState> = flow {
        emit(ProductUiState.Loading)
        try {
            repository.seedIfEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emit(ProductUiState.Error(LOAD_ERROR))
            return@flow
        }
        emitAll(
            repository.observeAll()
                .map<_, ProductUiState> { items ->
                    if (items.isEmpty()) ProductUiState.Empty
                    else ProductUiState.Content(items.map { it.toCatalogProduct() })
                }
                .catch { emit(ProductUiState.Error(LOAD_ERROR)) }
        )
    }

    private companion object {
        const val LOAD_ERROR = "No pudimos cargar el catálogo. Inténtalo de nuevo."
    }
}
