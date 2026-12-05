package com.proyecto.myapplicationtinkuy.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "products")
data class ProductEntity(
    @PrimaryKey val id: String,
    val title: String,
    val producer: String,
    val region: String,
    val unitPrice: Int,
    val category: String?,      // nombre de Category, o null (Retablo)
    val description: String,
    val photoName: String,      // nombre del drawable, ej. "product_alpaca"
    // Campos del contrato de Firestore (products/{id}), paso 1. El precio en céntimos llega en el paso 2.
    @ColumnInfo(name = "owner_id") val ownerId: String,        // productor dueño; "unassigned" mientras no exista
    @ColumnInfo(name = "category_id") val categoryId: String?, // id de categories; null (Retablo)
    val stock: Int,
    val unit: String,
    @ColumnInfo(name = "is_active") val isActive: Boolean
)