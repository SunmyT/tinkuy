package com.proyecto.myapplicationtinkuy.data.local.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Upsert
import com.proyecto.myapplicationtinkuy.data.local.entity.CartEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.CartItemEntity
import kotlinx.coroutines.flow.Flow

data class CartWithItems(
    @Embedded val cart: CartEntity,
    @Relation(parentColumn = "owner_id", entityColumn = "owner_id")
    val items: List<CartItemEntity>
)

@Dao
interface CartDao {
    @Transaction
    @Query("SELECT * FROM carts WHERE owner_id = :ownerId")
    fun observeByOwner(ownerId: String): Flow<CartWithItems?>

    @Transaction
    @Query("SELECT * FROM carts WHERE owner_id = :ownerId")
    suspend fun findByOwner(ownerId: String): CartWithItems?

    @Insert
    suspend fun insertCart(cart: CartEntity)

    @Query("UPDATE carts SET checkout_id = :checkoutId WHERE owner_id = :ownerId")
    suspend fun setCheckoutId(ownerId: String, checkoutId: String)

    @Query("UPDATE carts SET checkout_error = :error WHERE owner_id = :ownerId")
    suspend fun setCheckoutError(ownerId: String, error: String?)

    @Query("UPDATE cart_items SET checkout_rejection = :reason WHERE owner_id = :ownerId AND id = :lineId")
    suspend fun recordCheckoutRejection(ownerId: String, lineId: String, reason: String)

    @Upsert
    suspend fun upsertItem(item: CartItemEntity)

    @Query("DELETE FROM cart_items WHERE owner_id = :ownerId AND product_id = :productId")
    suspend fun deleteItem(ownerId: String, productId: String)

    @Query("UPDATE cart_items SET sync_status = 'PENDING_DELETE', quantity = 0, updated_at = :updatedAt WHERE owner_id = :ownerId")
    suspend fun markDeleted(ownerId: String, updatedAt: Long)

    @Query("DELETE FROM cart_items WHERE owner_id = :ownerId")
    suspend fun deleteItems(ownerId: String)
}
