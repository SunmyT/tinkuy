package com.proyecto.myapplicationtinkuy.model.catalog

/**
 * Modelos de negocio del catálogo (manual técnico, 11.1). Las pantallas no deben recibir las Entity de Room.
 * Los nombres CatalogProduct / CatalogCategory son transitorios: hoy existen las enum Product y Category,
 * que las pantallas aún usan. Cuando las pantallas pasen a estos modelos se podrán renombrar.
 *
 * Los campos siguen el contrato de Firestore (products/{id} y categories/{id}). El precio va en céntimos.
 */
data class CatalogCategory(
    val id: String,
    val name: String,
    val description: String,
    val isActive: Boolean,
    val updatedAt: Long
)

data class CatalogProduct(
    val id: String,
    val ownerId: String,
    val categoryId: String?,
    val name: String,
    val description: String,
    val priceCents: Long,
    val stock: Int,
    val unit: String,
    val imagePath: String,
    val isActive: Boolean,
    // Datos de presentación que el catálogo actual muestra; saldrán de users/{ownerId} más adelante.
    val producer: String,
    val region: String,
    val syncStatus: String = "SYNCED",
    val lastSyncError: String? = null
) {
    val hasIdentifiedOwner: Boolean get() = ownerId.isNotBlank() && ownerId != "unassigned"
}
