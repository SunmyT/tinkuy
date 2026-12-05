package com.proyecto.myapplicationtinkuy.ui.products

import com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct

/** Estado de la lista de productos que observan las pantallas Inicio y Catálogo. */
sealed interface ProductUiState {
    /** Cargando la primera lectura de Room. */
    data object Loading : ProductUiState

    /** Todavía no hay productos en el catálogo. */
    data object Empty : ProductUiState

    /** No se pudo leer o preparar el catálogo. La pantalla ofrece reintentar. */
    data class Error(val message: String) : ProductUiState

    data class Content(val products: List<CatalogProduct>) : ProductUiState
}
