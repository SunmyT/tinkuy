package com.proyecto.myapplicationtinkuy.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.proyecto.myapplicationtinkuy.data.local.entity.ProductEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ProductDao {
    @Query("SELECT * FROM products ORDER BY name")
    fun observeAll(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE is_active = 1 ORDER BY name")
    fun observeActive(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE id = :id")
    suspend fun getById(id: String): ProductEntity?

    @Query("SELECT COUNT(*) FROM products")
    suspend fun count(): Int

    @Upsert
    suspend fun upsert(item: ProductEntity)

    @Query("UPDATE products SET is_active = :active WHERE id = :id")
    suspend fun setActive(id: String, active: Boolean): Int

    @Query("SELECT * FROM products WHERE owner_id = :uid AND sync_status != 'SYNCED'")
    suspend fun pending(uid: String): List<ProductEntity>

    @Query("""
        UPDATE products SET name = :name, description = :description, category_id = :categoryId,
          price_cents = :price, stock = CASE WHEN sync_status = 'PENDING_CREATE'
              AND remote_updated_at IS NULL THEN :initialStock ELSE stock END,
          unit = :unit, image_path = :image, producer = :producer, region = :region,
          write_revision = :revision, last_sync_error = NULL,
          sync_status = CASE WHEN sync_status = 'PENDING_CREATE' THEN 'PENDING_CREATE' ELSE 'PENDING_UPDATE' END
        WHERE id = :id AND owner_id = :uid
    """)
    suspend fun editOwned(
        id: String, uid: String, name: String, description: String, categoryId: String?,
        price: Long, initialStock: Int, unit: String, image: String, producer: String, region: String, revision: String
    ): Int

    @Query("""
        UPDATE products SET is_active = :active, write_revision = :revision, last_sync_error = NULL,
          sync_status = CASE WHEN sync_status = 'PENDING_CREATE' THEN 'PENDING_CREATE' ELSE 'PENDING_UPDATE' END
        WHERE id = :id AND owner_id = :uid
    """)
    suspend fun setActiveOwned(id: String, uid: String, active: Boolean, revision: String): Int

    @Upsert
    suspend fun upsertAll(items: List<ProductEntity>)
}
