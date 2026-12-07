package com.proyecto.myapplicationtinkuy.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import androidx.room.Transaction
import com.proyecto.myapplicationtinkuy.data.local.entity.BuyerProfileEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.DismissedProposalEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.FavoriteEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BuyerDao {
    @Query("SELECT * FROM buyer_profiles WHERE owner_id = :ownerId")
    fun observeProfile(ownerId: String): Flow<BuyerProfileEntity?>

    @Query("SELECT * FROM buyer_profiles WHERE owner_id = :ownerId")
    suspend fun findProfile(ownerId: String): BuyerProfileEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertProfile(profile: BuyerProfileEntity): Long

    @Upsert
    suspend fun saveProfile(profile: BuyerProfileEntity)

    @Transaction
    suspend fun changeProfile(
        ownerId: String,
        update: (BuyerProfileEntity?) -> BuyerProfileEntity?
    ) {
        update(findProfile(ownerId))?.let { saveProfile(it) }
    }

    @Query("SELECT product_id FROM favorites WHERE owner_id = :ownerId ORDER BY product_id")
    fun observeFavoriteIds(ownerId: String): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addFavorite(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE owner_id = :ownerId AND product_id = :productId")
    suspend fun removeFavorite(ownerId: String, productId: String)

    @Query("SELECT proposal_id FROM dismissed_proposals WHERE owner_id = :ownerId")
    fun observeDismissedProposalIds(ownerId: String): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun dismissProposal(dismissal: DismissedProposalEntity)
}
