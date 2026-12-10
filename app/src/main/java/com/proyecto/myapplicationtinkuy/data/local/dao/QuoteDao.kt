package com.proyecto.myapplicationtinkuy.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.proyecto.myapplicationtinkuy.data.local.entity.QuoteEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface QuoteDao {
    @Query("SELECT * FROM quotes WHERE owner_id = :ownerId ORDER BY created_at_millis DESC, request_id DESC")
    fun observeByOwner(ownerId: String): Flow<List<QuoteEntity>>

    @Query("SELECT * FROM quotes WHERE owner_id = :ownerId AND request_id = :requestId")
    suspend fun find(ownerId: String, requestId: String): QuoteEntity?

    @Query("SELECT * FROM quotes WHERE owner_id = :uid OR producer_id = :uid ORDER BY created_at_millis DESC")
    fun observeByParticipant(uid: String): Flow<List<QuoteEntity>>

    @Query("SELECT * FROM quotes WHERE owner_id = :uid AND producer_id != '' AND status = 'PENDING' AND sync_status != 'SYNCED'")
    suspend fun pending(uid: String): List<QuoteEntity>

    @Upsert
    suspend fun upsert(quote: QuoteEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(quote: QuoteEntity)
}
