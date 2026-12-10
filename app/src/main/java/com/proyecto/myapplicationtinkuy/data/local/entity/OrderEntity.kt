package com.proyecto.myapplicationtinkuy.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "orders",
    indices = [Index(value = ["buyer_id", "source_type", "source_id"], unique = true)]
)
data class OrderEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "buyer_id") val buyerId: String,
    @ColumnInfo(name = "producer_id") val producerId: String,
    @ColumnInfo(name = "source_type") val sourceType: String,
    @ColumnInfo(name = "source_id") val sourceId: String,
    @ColumnInfo(name = "created_epoch_day") val createdEpochDay: Long,
    val status: String,
    @ColumnInfo(name = "shipping_cents") val shippingCents: Long,
    // Estado técnico de sincronización con Firestore; separado del estado comercial (status).
    @ColumnInfo(name = "sync_status") val syncStatus: String,
    @ColumnInfo(name = "last_sync_error") val lastSyncError: String? = null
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
    @ColumnInfo(name = "unit_price_cents") val unitPriceCents: Long,
    @ColumnInfo(name = "original_unit_price_cents") val originalUnitPriceCents: Long? = null
)

/** Historial de estados: quién cambió el pedido, cuándo y de qué estado a cuál. */
@Entity(
    tableName = "order_events",
    foreignKeys = [ForeignKey(
        entity = OrderEntity::class,
        parentColumns = ["id"],
        childColumns = ["order_id"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index(value = ["order_id"])]
)
data class OrderEventEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "order_id") val orderId: String,
    @ColumnInfo(name = "from_status") val fromStatus: String?,
    @ColumnInfo(name = "to_status") val toStatus: String,
    @ColumnInfo(name = "actor_id") val actorId: String,
    @ColumnInfo(name = "created_at") val createdAt: Long
)
