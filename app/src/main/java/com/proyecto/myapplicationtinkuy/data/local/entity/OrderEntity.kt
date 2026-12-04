package com.proyecto.myapplicationtinkuy.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "orders",
    indices = [Index(value = ["owner_id", "request_id"], unique = true)]
)
data class OrderEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "owner_id") val ownerId: String,
    @ColumnInfo(name = "request_id") val requestId: String,
    @ColumnInfo(name = "created_epoch_day") val createdEpochDay: Long,
    val status: String,
    @ColumnInfo(name = "shipping_cents") val shippingCents: Long
)

@Entity(
    tableName = "order_items",
    primaryKeys = ["order_id", "position"],
    foreignKeys = [ForeignKey(
        entity = OrderEntity::class,
        parentColumns = ["id"],
        childColumns = ["order_id"],
        onDelete = ForeignKey.CASCADE
    )]
)
data class OrderItemEntity(
    @ColumnInfo(name = "order_id") val orderId: String,
    val position: Int,
    @ColumnInfo(name = "product_id") val productId: String,
    val quantity: Int,
    @ColumnInfo(name = "product_name") val productName: String,
    @ColumnInfo(name = "unit_price_cents") val unitPriceCents: Long
)
