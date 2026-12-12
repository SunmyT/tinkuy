package com.proyecto.myapplicationtinkuy.data.local.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Upsert
import com.proyecto.myapplicationtinkuy.data.local.entity.OrderEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.OrderEventEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.OrderItemEntity
import kotlinx.coroutines.flow.Flow

data class OrderWithItems(
    @Embedded val order: OrderEntity,
    @Relation(parentColumn = "id", entityColumn = "order_id")
    val items: List<OrderItemEntity>
)

@Dao
interface OrderDao {
    @Transaction
    @Query("SELECT * FROM orders WHERE buyer_id = :buyerId ORDER BY created_epoch_day DESC, rowid DESC")
    // Observa las propuestas que recibió el comprador.
    fun observeByBuyer(buyerId: String): Flow<List<OrderWithItems>>

    @Transaction
    @Query("SELECT * FROM orders WHERE buyer_id = :uid OR producer_id = :uid ORDER BY created_epoch_day DESC, rowid DESC")
    // Observa las operaciones donde la cuenta participa como compradora o productora.
    fun observeByParticipant(uid: String): Flow<List<OrderWithItems>>

    @Transaction
    @Query("SELECT * FROM orders WHERE buyer_id = :buyerId AND source_type = :sourceType AND source_id = :sourceId")
    // Busca el pedido por cuenta y origen para reutilizarlo en los reintentos.
    suspend fun findBySource(buyerId: String, sourceType: String, sourceId: String): OrderWithItems?

    @Transaction
    @Query("SELECT * FROM orders WHERE id = :orderId")
    // Busca localmente el registro que corresponde a ese identificador.
    suspend fun findById(orderId: String): OrderWithItems?

    @Query("SELECT * FROM order_events WHERE order_id = :orderId ORDER BY created_at, rowid")
    // Observa los cambios de estado guardados para un pedido.
    fun observeEvents(orderId: String): Flow<List<OrderEventEntity>>

    @Query("SELECT e.* FROM order_events e JOIN orders o ON o.id = e.order_id WHERE e.order_id = :orderId AND (o.buyer_id = :uid OR o.producer_id = :uid) ORDER BY e.created_at, e.rowid")
    // Observa los eventos de los pedidos en los que participa la cuenta.
    fun observeParticipantEvents(uid: String, orderId: String): Flow<List<OrderEventEntity>>

    @Insert
    // Guarda quién cambió el estado del pedido y cuándo ocurrió.
    suspend fun insertEvent(event: OrderEventEntity)

    @Query("UPDATE orders SET status = :status, sync_status = :syncStatus, last_sync_error = NULL WHERE id = :orderId")
    // Cambia el estado del pedido solo cuando la transición está permitida y deja un evento.
    suspend fun updateStatus(orderId: String, status: String, syncStatus: String)

    @Insert
    // Guarda la cabecera del pedido en Room.
    suspend fun insertOrder(order: OrderEntity)

    @Insert
    // Guarda las líneas del pedido en Room.
    suspend fun insertItems(items: List<OrderItemEntity>)

    @Transaction
    @Query("SELECT * FROM orders WHERE (buyer_id = :uid OR producer_id = :uid) AND sync_status IN ('PENDING_CREATE', 'PENDING_UPDATE') ORDER BY rowid")
    // Lee los registros locales pendientes de sincronización.
    suspend fun pending(uid: String): List<OrderWithItems>

    @Query("SELECT * FROM orders WHERE buyer_id = :uid AND source_type = 'CART' AND sync_status = 'PENDING_CREATE'")
    // Observa los orígenes de carrito que todavía esperan confirmación del servidor.
    fun observePendingCartSources(uid: String): Flow<List<OrderEntity>>

    @Query("DELETE FROM orders WHERE id = :id AND sync_status = 'PENDING_CREATE'")
    // Elimina únicamente una compra local que el servidor no confirmó.
    suspend fun deleteUnconfirmed(id: String)

    @Query("DELETE FROM order_items WHERE order_id = :id")
    // Quita las líneas locales del pedido para reemplazarlas con su versión recibida.
    suspend fun deleteOrderItems(id: String)

    @Query("SELECT * FROM order_events WHERE order_id = :orderId ORDER BY created_at, rowid")
    // Reúne los eventos que se muestran en el historial del pedido.
    suspend fun eventHistory(orderId: String): List<OrderEventEntity>

    @Upsert
    // Guarda el pedido con sus líneas y el primer evento sin duplicar su origen.
    suspend fun saveOrder(order: OrderEntity)

    @Upsert
    // Incorpora los eventos de Firestore al historial local.
    suspend fun insertRemoteEvents(events: List<OrderEventEntity>)

    @Query("DELETE FROM order_events WHERE order_id = :orderId AND id IN (:ids)")
    // Elimina eventos locales que duplican un cambio de estado ya recibido.
    suspend fun removeDuplicateRemoteEvents(orderId: String, ids: List<String>)
}
