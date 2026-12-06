package com.proyecto.myapplicationtinkuy.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "buyer_profiles")
data class BuyerProfileEntity(
    @PrimaryKey @ColumnInfo(name = "owner_id") val ownerId: String,
    val name: String,
    val phone: String,
    val department: String,
    val province: String,
    val district: String,
    val names: String? = null,
    val surnames: String? = null,
    val email: String? = null,
    @ColumnInfo(name = "photo_path") val photoPath: String? = null,
    @ColumnInfo(name = "created_at") val createdAt: Long? = null,
    @ColumnInfo(name = "updated_at") val updatedAt: Long? = null,
    @ColumnInfo(name = "sync_status") val syncStatus: String? = null,
    val revision: String? = null
)

@Entity(tableName = "favorites", primaryKeys = ["owner_id", "product_id"])
data class FavoriteEntity(
    @ColumnInfo(name = "owner_id") val ownerId: String,
    @ColumnInfo(name = "product_id") val productId: String
)

@Entity(tableName = "dismissed_proposals", primaryKeys = ["owner_id", "proposal_id"])
data class DismissedProposalEntity(
    @ColumnInfo(name = "owner_id") val ownerId: String,
    @ColumnInfo(name = "proposal_id") val proposalId: String
)
