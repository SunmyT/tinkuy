package com.proyecto.myapplicationtinkuy.data.repository

import com.proyecto.myapplicationtinkuy.data.local.entity.ProductEntity
import com.proyecto.myapplicationtinkuy.model.catalog.CatalogCategory
import com.proyecto.myapplicationtinkuy.model.catalog.ProductDraft
import kotlinx.coroutines.flow.Flow

interface ProductRepository {
    // Observa los registros de la tabla local correspondiente.
    fun observeAll(): Flow<List<ProductEntity>>
    // Observa los productos activos en Room.
    fun observeActive(): Flow<List<ProductEntity>>
    // Observa las categorías que usa el catálogo para clasificar los productos.
    fun observeCategories(): Flow<List<CatalogCategory>>
    // Busca localmente el registro que corresponde a ese identificador.
    suspend fun getById(id: String): ProductEntity?

    // Guarda un producto activo y devuelve su identificador para sincronizarlo.
    suspend fun create(draft: ProductDraft): String

    // Edita los datos de un producto conservando su visibilidad.
    suspend fun update(id: String, draft: ProductDraft)

    // Cambia la visibilidad del producto sin modificar su stock.
    suspend fun setActive(id: String, ownerId: String, active: Boolean)

    // Oculta un producto conservando su registro y sus referencias.
    suspend fun deactivate(id: String, ownerId: String) = setActive(id, ownerId, false)
}

// Valida que el producto se pueda comprar o cotizar desde esta cuenta.
internal fun requireCommercialProduct(product: ProductEntity?, buyerId: String): ProductEntity {
    require(product != null && product.isActive) { "El producto no está disponible." }
    require(product.ownerId.isNotBlank() && product.ownerId != "unassigned") {
        "El producto todavía no tiene un productor identificado."
    }
    require(product.ownerId != buyerId) { "El comprador y el productor deben ser cuentas distintas." }
    return product
}
