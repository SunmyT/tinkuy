package com.proyecto.myapplicationtinkuy.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.proyecto.myapplicationtinkuy.data.local.entity.ProposalEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ProposalDao {
    @Query("SELECT * FROM proposals WHERE buyer_id = :buyerId ORDER BY created_at DESC, id DESC")
    fun observeByBuyer(buyerId: String): Flow<List<ProposalEntity>>

    @Query("SELECT * FROM proposals WHERE producer_id = :uid ORDER BY created_at DESC, id DESC")
    fun observeByProducer(uid: String): Flow<List<ProposalEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM proposals WHERE buyer_id = :uid AND request_id = :requestId AND status = 'ACCEPTED')")
    suspend fun hasAccepted(uid: String, requestId: String): Boolean

    @Query("SELECT * FROM proposals WHERE id = :id AND (buyer_id = :userId OR producer_id = :userId)")
    suspend fun find(id: String, userId: String): ProposalEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(proposal: ProposalEntity): Long

    @Upsert
    suspend fun upsert(proposal: ProposalEntity)

    @Query(
        "UPDATE proposals SET status = :status, updated_at = :updatedAt, sync_status = :syncStatus, last_sync_error = NULL " +
                "WHERE id = :id AND buyer_id = :buyerId AND status = :expectedStatus"
    )
    suspend fun updateStatus(id: String, buyerId: String, status: String, expectedStatus: String, updatedAt: Long, syncStatus: String): Int

    @Query(
        "SELECT * FROM proposals WHERE (buyer_id = :userId OR producer_id = :userId) " +
                "AND sync_status IN ('PENDING_CREATE', 'PENDING_UPDATE')"
    )
    suspend fun pending(userId: String): List<ProposalEntity>
}
