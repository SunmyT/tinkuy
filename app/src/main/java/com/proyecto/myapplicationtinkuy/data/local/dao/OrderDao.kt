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
    fun observeByBuyer(buyerId: String): Flow<List<OrderWithItems>>

    @Transaction
    @Query("SELECT * FROM orders WHERE buyer_id = :uid OR producer_id = :uid ORDER BY created_epoch_day DESC, rowid DESC")
    fun observeByParticipant(uid: String): Flow<List<OrderWithItems>>

    @Transaction
    @Query("SELECT * FROM orders WHERE buyer_id = :buyerId AND source_type = :sourceType AND source_id = :sourceId")
    suspend fun findBySource(buyerId: String, sourceType: String, sourceId: String): OrderWithItems?

    @Transaction
    @Query("SELECT * FROM orders WHERE id = :orderId")
    suspend fun findById(orderId: String): OrderWithItems?

    @Query("SELECT * FROM order_events WHERE order_id = :orderId ORDER BY created_at, rowid")
    fun observeEvents(orderId: String): Flow<List<OrderEventEntity>>

    @Query("SELECT e.* FROM order_events e JOIN orders o ON o.id = e.order_id WHERE e.order_id = :orderId AND (o.buyer_id = :uid OR o.producer_id = :uid) ORDER BY e.created_at, e.rowid")
    fun observeParticipantEvents(uid: String, orderId: String): Flow<List<OrderEventEntity>>

    @Insert
    suspend fun insertEvent(event: OrderEventEntity)

    @Query("UPDATE orders SET status = :status, sync_status = :syncStatus, last_sync_error = NULL WHERE id = :orderId")
    suspend fun updateStatus(orderId: String, status: String, syncStatus: String)

    @Insert
    suspend fun insertOrder(order: OrderEntity)

    @Insert
    suspend fun insertItems(items: List<OrderItemEntity>)

    @Transaction
    @Query("SELECT * FROM orders WHERE (buyer_id = :uid OR producer_id = :uid) AND sync_status IN ('PENDING_CREATE', 'PENDING_UPDATE')")
    suspend fun pending(uid: String): List<OrderWithItems>

    @Query("SELECT source_id FROM orders WHERE buyer_id = :uid AND source_type = 'CART' AND sync_status = 'PENDING_CREATE'")
    fun observePendingCartSources(uid: String): Flow<List<String>>

    @Query("DELETE FROM orders WHERE id = :id AND sync_status = 'PENDING_CREATE'")
    suspend fun deleteUnconfirmed(id: String)

    @Query("DELETE FROM order_items WHERE order_id = :id")
    suspend fun deleteOrderItems(id: String)

    @Query("SELECT * FROM order_events WHERE order_id = :orderId ORDER BY created_at, rowid")
    suspend fun eventHistory(orderId: String): List<OrderEventEntity>

    @Upsert
    suspend fun saveOrder(order: OrderEntity)

    @Upsert
    suspend fun insertRemoteEvents(events: List<OrderEventEntity>)

    @Query("DELETE FROM order_events WHERE order_id = :orderId AND id IN (:ids)")
    suspend fun removeDuplicateRemoteEvents(orderId: String, ids: List<String>)
}
