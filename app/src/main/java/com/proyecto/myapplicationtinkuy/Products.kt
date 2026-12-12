package com.proyecto.myapplicationtinkuy

import com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct
import com.proyecto.myapplicationtinkuy.data.mapper.categoryId
import java.text.Normalizer
import java.util.Locale

private val combiningMarks = Regex("\\p{M}+")
private val whitespace = Regex("\\s+")

// Quita las diferencias de mayúsculas y tildes para comparar textos en la búsqueda.
private fun String.searchable(): String =
    Normalizer.normalize(lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(combiningMarks, "")

internal enum class Category(val label: String) {
    All("Todos"),
    Textiles("Textiles"),
    Ceramics("Cerámica"),
    Food("Alimentos")
}

// Une los datos del producto y del productor que participan en la búsqueda.
private fun CatalogProduct.searchText(): String =
    listOf(
        name, producer, producerLocation,
        Category.entries.firstOrNull { it != Category.All && it.categoryId() == categoryId }?.label.orEmpty(),
        description
    ).joinToString(" ").searchable()

// Filtra por la categoría elegida y por todas las palabras de la búsqueda.
internal fun Category.filter(items: List<CatalogProduct>, query: String): List<CatalogProduct> {
    val terms = query.trim().searchable().split(whitespace).filter(String::isNotEmpty)
    return items.filter { item ->
        (this == Category.All || item.categoryId == this.categoryId()) &&
                terms.all { it in item.searchText() }
    }
}

// Selecciona hasta cuatro productos con stock y ordena primero los que vendieron más unidades.
internal fun Category.featured(items: List<CatalogProduct>, soldUnits: Map<String, Long> = emptyMap()): List<CatalogProduct> =
    filter(items, "").asSequence()
        .filter { it.isActive && it.stock > 0 }
        .sortedWith(compareByDescending<CatalogProduct> { soldUnits[it.id]?.coerceAtLeast(0L) ?: 0L }
            .thenBy(CatalogProduct::name).thenBy(CatalogProduct::id))
        .distinctBy(CatalogProduct::id)
        .take(4)
        .toList()
