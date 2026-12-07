package com.proyecto.myapplicationtinkuy

import androidx.room.Room
import com.proyecto.myapplicationtinkuy.data.mapper.toEntity
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.repository.CartChangedException
import com.proyecto.myapplicationtinkuy.data.repository.RoomCartRepository
import com.proyecto.myapplicationtinkuy.data.repository.RoomOrderRepository
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomCartRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun savedCartIsIsolatedAndRetainedUntilConfirmation() = runBlocking {
        val name = "cart-" + UUID.randomUUID() + ".db"
        try {
            val adjustedCheckoutId = withDatabase(name) { database ->
                val cart = RoomCartRepository(database)
                database.productDao().upsertAll(listOf(Product.Alpaca, Product.Coffee).map {
                    it.toEntity().copy(ownerId = "producer-a")
                })
                val initial = cart.observeByOwner("buyer-a").first()
                assertTrue(initial.items.isEmpty())
                val first = async { cart.changeQuantity("buyer-a", Product.Alpaca.name, 1) }
                val second = async { cart.changeQuantity("buyer-a", Product.Alpaca.name, 1) }
                first.await()
                second.await()
                val adjusted = cart.observeByOwner("buyer-a").first()
                assertNotEquals(initial.checkoutId, adjusted.checkoutId)
                val stale = runCatching { cart.checkout("buyer-a", initial.checkoutId) }
                assertTrue(stale.exceptionOrNull() is CartChangedException)
                adjusted.checkoutId
            }

            val savedOrderId = withDatabase(name) { database ->
                val cart = RoomCartRepository(database)
                val adjusted = cart.observeByOwner("buyer-a").first()
                assertEquals(adjustedCheckoutId, adjusted.checkoutId)
                assertEquals(2, adjusted.items.sumOf { it.quantity })

                assertTrue(cart.observeByOwner("buyer-b").first().items.isEmpty())
                val order = cart.checkout("buyer-a", adjusted.checkoutId)
                assertEquals(2, order.units)
                assertEquals(2, cart.observeByOwner("buyer-a").first().items.single().quantity)
                order.id
            }

            withDatabase(name) { database ->
                val cart = RoomCartRepository(database)
                assertEquals(2, cart.observeByOwner("buyer-a").first().items.single().quantity)
                assertEquals(savedOrderId, cart.checkout("buyer-a", adjustedCheckoutId).id)
                assertEquals(Product.Alpaca, cart.observeByOwner("buyer-a").first().items.single().product)
                assertEquals(1, RoomOrderRepository(database).observeByOwner("buyer-a").first().size)
            }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }

    @Test
    fun checkoutLeavesUnsupportedProducerGroupsIntactAndRetriesStable() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val cart = RoomCartRepository(database)
            database.productDao().upsertAll(listOf(
                Product.Alpaca.toEntity().copy(ownerId = "producer-a"),
                Product.Ceramic.toEntity().copy(ownerId = "producer-a"),
                Product.Coffee.toEntity().copy(ownerId = "producer-b")
            ))
            for (product in listOf(Product.Alpaca, Product.Ceramic, Product.Coffee)) {
                cart.changeQuantity("buyer-a", product.name, 1)
            }
            val initial = cart.observeByOwner("buyer-a").first()
            val first = cart.checkout("buyer-a", initial.checkoutId)
            assertEquals("producer-b", first.producerId)
            assertEquals(first.id, cart.checkout("buyer-a", initial.checkoutId).id)
            assertEquals(3, cart.observeByOwner("buyer-a").first().items.size)
            val orders = RoomOrderRepository(database)
            assertEquals(1, orders.observeByOwner("buyer-a").first().size)
            cart.changeQuantity("buyer-a", Product.Ceramic.name, -1)
            cart.checkout("buyer-a", cart.observeByOwner("buyer-a").first().checkoutId)
            assertEquals(setOf("producer-a", "producer-b"), orders.observeByOwner("buyer-a").first().map { it.producerId }.toSet())
        } finally {
            database.close()
        }
    }

    @Test
    fun checkoutRollsBackTheOrderIfWritingItsEventFails() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val cart = RoomCartRepository(database)
            database.productDao().upsert(Product.Alpaca.toEntity().copy(ownerId = "producer-a"))
            cart.changeQuantity("buyer-a", Product.Alpaca.name, 1)
            val initial = cart.observeByOwner("buyer-a").first()
            database.openHelper.writableDatabase.execSQL("""
                CREATE TRIGGER block_order_event BEFORE INSERT ON order_events
                BEGIN
                    SELECT RAISE(ABORT, 'checkout rollback test');
                END
            """.trimIndent())

            val failure = runCatching { cart.checkout("buyer-a", initial.checkoutId) }.exceptionOrNull()
            assertTrue(failure?.message?.contains("checkout rollback test") == true)
            assertEquals(initial, cart.observeByOwner("buyer-a").first())
            assertTrue(RoomOrderRepository(database).observeByOwner("buyer-a").first().isEmpty())
        } finally {
            database.close()
        }
        Unit
    }

    private suspend fun <T> withDatabase(name: String, test: suspend (AppDatabase) -> T): T {
        val database = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        return try {
            test(database)
        } finally {
            database.close()
        }
    }
}
