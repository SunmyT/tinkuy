package com.proyecto.myapplicationtinkuy.data.local.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import com.proyecto.myapplicationtinkuy.data.local.entity.OrderEntity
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
    @Query("SELECT * FROM orders WHERE buyer_id = :buyerId AND source_type = :sourceType AND source_id = :sourceId")
    suspend fun findBySource(buyerId: String, sourceType: String, sourceId: String): OrderWithItems?

    @Insert
    suspend fun insertOrder(order: OrderEntity)

    @Insert
    suspend fun insertItems(items: List<OrderItemEntity>)
}
