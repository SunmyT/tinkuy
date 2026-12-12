package com.proyecto.myapplicationtinkuy.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** Producto del catálogo. Sigue el contrato de Firestore products/{id}; el precio va en céntimos. */
@Entity(tableName = "products")
data class ProductEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "owner_id") val ownerId: String,        // UID del propietario. Los registros antiguos pueden quedar sin asignar.
    @ColumnInfo(name = "category_id") val categoryId: String?, // Referencia a la categoría cuando está registrada.
    val name: String,
    val description: String,
    @ColumnInfo(name = "price_cents") val priceCents: Long,
    val stock: Int,
    val unit: String,
    @ColumnInfo(name = "image_path") val imagePath: String,    // Dirección de la imagen. Los registros antiguos pueden conservar una clave local.
    @ColumnInfo(name = "is_active") val isActive: Boolean,
    val producer: String = "", // Campo antiguo que se conserva por compatibilidad con Room 16.
    val region: String = "", // Campo antiguo que se conserva por compatibilidad con Room 16.
    @ColumnInfo(name = "sync_status", defaultValue = "'SYNCED'") val syncStatus: String = "SYNCED",
    @ColumnInfo(name = "write_revision") val writeRevision: String? = null,
    @ColumnInfo(name = "remote_updated_at") val remoteUpdatedAt: Long? = null,
    @ColumnInfo(name = "last_sync_error") val lastSyncError: String? = null
)
