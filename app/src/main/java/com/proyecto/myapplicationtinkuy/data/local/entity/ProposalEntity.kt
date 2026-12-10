package com.proyecto.myapplicationtinkuy.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "proposals",
    indices = [
        Index(value = ["request_id"]),
        Index(value = ["buyer_id"]),
        Index(value = ["producer_id"])
    ]
)
data class ProposalEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "request_id") val requestId: String,
    @ColumnInfo(name = "buyer_id") val buyerId: String,
    @ColumnInfo(name = "producer_id") val producerId: String,
    @ColumnInfo(name = "unit_price_cents") val unitPriceCents: Long,
    @ColumnInfo(name = "total_cents") val totalCents: Long,
    @ColumnInfo(name = "estimated_days") val estimatedDays: Int,
    @ColumnInfo(name = "valid_until") val validUntil: String,
    val status: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    @ColumnInfo(name = "sync_status") val syncStatus: String,
    @ColumnInfo(name = "last_sync_error") val lastSyncError: String? = null,
    val details: String? = null,
    @ColumnInfo(name = "original_unit_price_cents") val originalUnitPriceCents: Long? = null
)
