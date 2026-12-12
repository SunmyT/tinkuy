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
    // Observa los registros que pertenecen a la cuenta indicada.
    fun observeByOwner(ownerId: String): Flow<List<QuoteEntity>>

    @Query("SELECT * FROM quotes WHERE owner_id = :ownerId AND request_id = :requestId")
    // Busca el registro de la cuenta y del identificador indicados.
    suspend fun find(ownerId: String, requestId: String): QuoteEntity?

    @Query("SELECT * FROM quotes WHERE owner_id = :uid OR producer_id = :uid ORDER BY created_at_millis DESC")
    // Observa las operaciones donde la cuenta participa como compradora o productora.
    fun observeByParticipant(uid: String): Flow<List<QuoteEntity>>

    @Query("SELECT * FROM quotes WHERE owner_id = :uid AND producer_id != '' AND status = 'PENDING' AND sync_status != 'SYNCED'")
    // Lee los registros locales pendientes de sincronización.
    suspend fun pending(uid: String): List<QuoteEntity>

    @Upsert
    // Inserta o actualiza el registro local según su identificador.
    suspend fun upsert(quote: QuoteEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    // Inserta la solicitud de cotización de la cuenta compradora.
    suspend fun insert(quote: QuoteEntity)
}
