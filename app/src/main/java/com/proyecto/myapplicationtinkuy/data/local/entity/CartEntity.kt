package com.proyecto.myapplicationtinkuy.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

@Entity(tableName = "carts")
data class CartEntity(
    @PrimaryKey @ColumnInfo(name = "owner_id") val ownerId: String,
    @ColumnInfo(name = "checkout_id") val checkoutId: String,
    @ColumnInfo(name = "checkout_error") val checkoutError: String? = null
)

@Entity(
    tableName = "cart_items",
    primaryKeys = ["owner_id", "product_id"],
    foreignKeys = [ForeignKey(
        entity = CartEntity::class,
        parentColumns = ["owner_id"],
        childColumns = ["owner_id"],
        onDelete = ForeignKey.CASCADE
    )]
)
data class CartItemEntity(
    @ColumnInfo(name = "owner_id") val ownerId: String,
    @ColumnInfo(name = "product_id") val productId: String,
    val quantity: Int,
    @ColumnInfo(defaultValue = "''") val id: String = "",
    @ColumnInfo(name = "updated_at", defaultValue = "0") val updatedAt: Long = 0,
    @ColumnInfo(name = "sync_status", defaultValue = "'PENDING_CREATE'") val syncStatus: String = "PENDING_CREATE",
    @ColumnInfo(name = "checkout_rejection") val checkoutRejection: String? = null
)
