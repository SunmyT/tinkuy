package com.proyecto.myapplicationtinkuy.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.proyecto.myapplicationtinkuy.data.local.entity.QuoteEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface QuoteDao {
    @Query("SELECT * FROM quotes WHERE owner_id = :ownerId ORDER BY created_at_millis DESC, request_id DESC")
    fun observeByOwner(ownerId: String): Flow<List<QuoteEntity>>

    @Query("SELECT * FROM quotes WHERE owner_id = :ownerId AND request_id = :requestId")
    suspend fun find(ownerId: String, requestId: String): QuoteEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(quote: QuoteEntity)
}
