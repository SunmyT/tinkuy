package com.proyecto.myapplicationtinkuy.data.repository

import com.proyecto.myapplicationtinkuy.data.local.entity.ProductEntity
import com.proyecto.myapplicationtinkuy.model.catalog.CatalogCategory
import com.proyecto.myapplicationtinkuy.model.catalog.ProductDraft
import kotlinx.coroutines.flow.Flow

interface ProductRepository {
    fun observeAll(): Flow<List<ProductEntity>>
    /** Solo los productos activos: es lo que ve el comprador en el catálogo. */
    fun observeActive(): Flow<List<ProductEntity>>
    fun observeCategories(): Flow<List<CatalogCategory>>
    suspend fun getById(id: String): ProductEntity?
    suspend fun seedIfEmpty()

    /** Crea un producto activo y devuelve su id. Lanza IllegalArgumentException si los datos no son válidos. */
    suspend fun create(draft: ProductDraft): String

    /** Edita un producto existente. Conserva su estado activo/inactivo. */
    suspend fun update(id: String, draft: ProductDraft)

    /** Lo oculta del catálogo sin borrarlo: los pedidos antiguos siguen apuntando a él. */
    suspend fun deactivate(id: String, ownerId: String)
}

internal fun requireCommercialProduct(product: ProductEntity?, buyerId: String): ProductEntity {
    require(product != null && product.isActive) { "El producto no está disponible." }
    require(product.ownerId.isNotBlank() && product.ownerId != "unassigned") {
        "El producto todavía no tiene un productor identificado."
    }
    require(product.ownerId != buyerId) { "El comprador y el productor deben ser cuentas distintas." }
    return product
}
