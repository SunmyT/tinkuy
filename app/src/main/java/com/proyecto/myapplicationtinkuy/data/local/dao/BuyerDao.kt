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
    // Observa los datos del perfil guardado para la cuenta indicada.
    fun observeProfile(ownerId: String): Flow<BuyerProfileEntity?>

    @Query("SELECT * FROM buyer_profiles WHERE owner_id = :ownerId")
    // Busca en Room el perfil de una cuenta concreta.
    suspend fun findProfile(ownerId: String): BuyerProfileEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    // Guarda por primera vez el perfil en la base local.
    suspend fun insertProfile(profile: BuyerProfileEntity): Long

    @Upsert
    // Guarda los datos editados del perfil y prepara su sincronización.
    suspend fun saveProfile(profile: BuyerProfileEntity)

    @Transaction
    // Actualiza un perfil local tras comparar su estado dentro de la misma transacción.
    suspend fun changeProfile(
        ownerId: String,
        update: (BuyerProfileEntity?) -> BuyerProfileEntity?
    ) {
        update(findProfile(ownerId))?.let { saveProfile(it) }
    }

    @Query("SELECT product_id FROM favorites WHERE owner_id = :ownerId ORDER BY product_id")
    // Observa los identificadores que la cuenta guardó como favoritos.
    fun observeFavoriteIds(ownerId: String): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    // Guarda un producto en los favoritos de su cuenta.
    suspend fun addFavorite(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE owner_id = :ownerId AND product_id = :productId")
    // Quita un producto de los favoritos de la cuenta.
    suspend fun removeFavorite(ownerId: String, productId: String)

    @Query("SELECT proposal_id FROM dismissed_proposals WHERE owner_id = :ownerId")
    // Observa las propuestas que la cuenta decidió quitar de su lista.
    fun observeDismissedProposalIds(ownerId: String): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    // Guarda que la cuenta descartó una propuesta de su lista.
    suspend fun dismissProposal(dismissal: DismissedProposalEntity)
}
