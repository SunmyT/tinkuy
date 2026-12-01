package com.proyecto.myapplicationtinkuy.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.proyecto.myapplicationtinkuy.data.local.entity.ProposalEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ProposalDao {
    @Query("SELECT * FROM proposals WHERE buyer_id = :buyerId ORDER BY created_at DESC, id DESC")
    fun observeByBuyer(buyerId: String): Flow<List<ProposalEntity>>

    @Query("SELECT * FROM proposals WHERE id = :id AND (buyer_id = :userId OR producer_id = :userId)")
    suspend fun find(id: String, userId: String): ProposalEntity?

    @Upsert
    suspend fun upsert(proposal: ProposalEntity)

    @Query(
        "UPDATE proposals SET status = :status, updated_at = :updatedAt, sync_status = :syncStatus " +
                "WHERE id = :id AND buyer_id = :buyerId"
    )
    suspend fun updateStatus(id: String, buyerId: String, status: String, updatedAt: Long, syncStatus: String): Int

    @Query(
        "SELECT * FROM proposals WHERE (buyer_id = :userId OR producer_id = :userId) " +
                "AND sync_status != 'SYNCED'"
    )
    suspend fun pending(userId: String): List<ProposalEntity>
}