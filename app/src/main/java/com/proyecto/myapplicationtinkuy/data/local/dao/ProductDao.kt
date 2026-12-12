package com.proyecto.myapplicationtinkuy.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.proyecto.myapplicationtinkuy.data.local.entity.ProductEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ProductDao {
    @Query("SELECT * FROM products ORDER BY name")
    // Observa los registros de la tabla local correspondiente.
    fun observeAll(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE is_active = 1 ORDER BY name")
    // Observa los productos activos en Room.
    fun observeActive(): Flow<List<ProductEntity>>

    @Query("SELECT * FROM products WHERE id = :id")
    // Busca localmente el registro que corresponde a ese identificador.
    suspend fun getById(id: String): ProductEntity?

    @Query("SELECT COUNT(*) FROM products")
    // Cuenta los productos guardados en Room.
    suspend fun count(): Int

    @Upsert
    // Inserta o actualiza el registro local según su identificador.
    suspend fun upsert(item: ProductEntity)

    @Query("UPDATE products SET is_active = :active WHERE id = :id")
    // Cambia la visibilidad del producto sin modificar su stock.
    suspend fun setActive(id: String, active: Boolean): Int

    @Query("SELECT * FROM products WHERE owner_id = :uid AND sync_status NOT IN ('SYNCED', 'RETIRED')")
    // Lee los registros locales pendientes de sincronización.
    suspend fun pending(uid: String): List<ProductEntity>

    @Query("SELECT id FROM products WHERE remote_updated_at IS NOT NULL AND sync_status != 'RETIRED'")
    // Obtiene los identificadores de productos que Room recibió de Firestore.
    suspend fun cachedRemoteIds(): List<String>

    @Query("UPDATE products SET is_active = 0, sync_status = 'RETIRED', last_sync_error = NULL WHERE id = :id")
    // Oculta la copia local de un producto que ya no está en el catálogo remoto.
    suspend fun markRemovedFromCatalog(id: String)

    @Query("""
        UPDATE products SET name = :name, description = :description, category_id = :categoryId,
          price_cents = :price, stock = CASE WHEN sync_status = 'PENDING_CREATE'
              AND remote_updated_at IS NULL THEN :initialStock ELSE stock END,
          unit = :unit, image_path = :image,
          write_revision = :revision, last_sync_error = NULL,
          sync_status = CASE WHEN sync_status = 'PENDING_CREATE' THEN 'PENDING_CREATE' ELSE 'PENDING_UPDATE' END
        WHERE id = :id AND owner_id = :uid
    """)
    // Edita los campos del producto si pertenece al productor indicado.
    suspend fun editOwned(
        id: String, uid: String, name: String, description: String, categoryId: String?,
        price: Long, initialStock: Int, unit: String, image: String, revision: String
    ): Int

    @Query("""
        UPDATE products SET is_active = :active, write_revision = :revision, last_sync_error = NULL,
          sync_status = CASE WHEN sync_status = 'PENDING_CREATE' THEN 'PENDING_CREATE' ELSE 'PENDING_UPDATE' END
        WHERE id = :id AND owner_id = :uid
    """)
    // Cambia la visibilidad en Room solo si el producto pertenece al propietario indicado.
    suspend fun setActiveOwned(id: String, uid: String, active: Boolean, revision: String): Int

    @Upsert
    // Inserta o actualiza los registros recibidos en la tabla local.
    suspend fun upsertAll(items: List<ProductEntity>)
}
