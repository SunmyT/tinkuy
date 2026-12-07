package com.proyecto.myapplicationtinkuy.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** Producto del catálogo. Sigue el contrato de Firestore products/{id}; el precio va en céntimos. */
@Entity(tableName = "products")
data class ProductEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "owner_id") val ownerId: String,        // productor dueño; "unassigned" mientras no exista
    @ColumnInfo(name = "category_id") val categoryId: String?, // id de categories; null (Retablo)
    val name: String,
    val description: String,
    @ColumnInfo(name = "price_cents") val priceCents: Long,
    val stock: Int,
    val unit: String,
    @ColumnInfo(name = "image_path") val imagePath: String,    // hoy: clave del drawable; luego, ruta en Storage
    @ColumnInfo(name = "is_active") val isActive: Boolean,
    // Datos de presentación que el catálogo actual muestra; saldrán de users/{ownerId} más adelante.
    val producer: String,
    val region: String,
    @ColumnInfo(name = "sync_status", defaultValue = "'SYNCED'") val syncStatus: String = "SYNCED",
    @ColumnInfo(name = "write_revision") val writeRevision: String? = null,
    @ColumnInfo(name = "remote_updated_at") val remoteUpdatedAt: Long? = null,
    @ColumnInfo(name = "last_sync_error") val lastSyncError: String? = null
)
