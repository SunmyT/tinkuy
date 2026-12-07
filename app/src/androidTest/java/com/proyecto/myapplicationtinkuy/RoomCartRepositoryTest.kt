package com.proyecto.myapplicationtinkuy

import androidx.room.Room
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
    fun savedCartIsIsolatedAndRemainsEmptyAfterIdempotentCheckout() = runBlocking {
        val name = "cart-" + UUID.randomUUID() + ".db"
        try {
            val adjustedCheckoutId = withDatabase(name) { database ->
                val cart = RoomCartRepository(database)
                val initial = cart.observeByOwner("buyer-a").first()
                assertTrue(initial.items.isEmpty())
                val first = async { cart.changeQuantity("buyer-a", Product.Alpaca, 1) }
                val second = async { cart.changeQuantity("buyer-a", Product.Alpaca, 1) }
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
                assertTrue(cart.observeByOwner("buyer-a").first().items.isEmpty())
                order.id
            }

            withDatabase(name) { database ->
                val cart = RoomCartRepository(database)
                assertTrue(cart.observeByOwner("buyer-a").first().items.isEmpty())
                cart.changeQuantity("buyer-a", Product.Coffee, 1)
                assertEquals(savedOrderId, cart.checkout("buyer-a", adjustedCheckoutId).id)
                assertEquals(Product.Coffee, cart.observeByOwner("buyer-a").first().items.single().product)
                assertEquals(1, RoomOrderRepository(database).observeByOwner("buyer-a").first().size)
            }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }

    @Test
    fun checkoutRollsBackTheOrderIfClearingTheCartFails() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val cart = RoomCartRepository(database)
            cart.changeQuantity("buyer-a", Product.Alpaca, 1)
            val initial = cart.observeByOwner("buyer-a").first()
            database.openHelper.writableDatabase.execSQL("""
                CREATE TRIGGER block_cart_clear BEFORE UPDATE OF sync_status ON cart_items
                WHEN NEW.sync_status = 'PENDING_DELETE'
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
