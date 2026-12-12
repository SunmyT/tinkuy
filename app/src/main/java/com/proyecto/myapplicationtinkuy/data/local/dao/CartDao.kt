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
    // Observa los registros que pertenecen a la cuenta indicada.
    fun observeByOwner(ownerId: String): Flow<CartWithItems?>

    @Transaction
    @Query("SELECT * FROM carts WHERE owner_id = :ownerId")
    // Busca el registro guardado para el propietario indicado.
    suspend fun findByOwner(ownerId: String): CartWithItems?

    @Insert
    // Crea la cabecera del carrito de la cuenta.
    suspend fun insertCart(cart: CartEntity)

    @Query("UPDATE carts SET checkout_id = :checkoutId WHERE owner_id = :ownerId")
    // Guarda el identificador de la confirmación en la cabecera del carrito.
    suspend fun setCheckoutId(ownerId: String, checkoutId: String)

    @Query("UPDATE carts SET checkout_error = :error WHERE owner_id = :ownerId")
    // Guarda el motivo por el que no se pudo confirmar la compra.
    suspend fun setCheckoutError(ownerId: String, error: String?)

    @Query("UPDATE cart_items SET checkout_rejection = :reason WHERE owner_id = :ownerId AND id = :lineId")
    // Guarda el motivo por el que el servidor rechazó una compra.
    suspend fun recordCheckoutRejection(ownerId: String, lineId: String, reason: String)

    @Upsert
    // Guarda o actualiza una línea del carrito de la cuenta.
    suspend fun upsertItem(item: CartItemEntity)

    @Query("DELETE FROM cart_items WHERE owner_id = :ownerId AND product_id = :productId")
    // Elimina una línea concreta del carrito indicado.
    suspend fun deleteItem(ownerId: String, productId: String)

    @Query("UPDATE cart_items SET sync_status = 'PENDING_DELETE', quantity = 0, updated_at = :updatedAt WHERE owner_id = :ownerId")
    // Marca la línea local como borrada para sincronizar su retiro.
    suspend fun markDeleted(ownerId: String, updatedAt: Long)

    @Query("DELETE FROM cart_items WHERE owner_id = :ownerId")
    // Retira las líneas seleccionadas del carrito de la cuenta.
    suspend fun deleteItems(ownerId: String)
}
