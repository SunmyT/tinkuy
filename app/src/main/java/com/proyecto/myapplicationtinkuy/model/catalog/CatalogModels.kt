package com.proyecto.myapplicationtinkuy.model.catalog

// Modelos que usa la interfaz en lugar de acceder directamente a las tablas de Room.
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
    val producer: String,
    val producerLocation: String = "",
    val syncStatus: String = "SYNCED",
    val lastSyncError: String? = null
) {
    val hasIdentifiedOwner: Boolean get() = ownerId.isNotBlank() && ownerId != "unassigned"
}
