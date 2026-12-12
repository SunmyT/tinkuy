package com.proyecto.myapplicationtinkuy.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.proyecto.myapplicationtinkuy.data.local.entity.CategoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY name")
    // Observa los registros de la tabla local correspondiente.
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE id = :id")
    // Busca localmente el registro que corresponde a ese identificador.
    suspend fun getById(id: String): CategoryEntity?

    @Query("SELECT COUNT(*) FROM categories")
    // Cuenta las categorías registradas en Room.
    suspend fun count(): Int

    @Upsert
    // Inserta o actualiza los registros recibidos en la tabla local.
    suspend fun upsertAll(items: List<CategoryEntity>)
}
