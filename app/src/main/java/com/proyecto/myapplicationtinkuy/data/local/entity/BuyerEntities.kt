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
    val district: String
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
