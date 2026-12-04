package com.proyecto.myapplicationtinkuy

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.repository.RoomOrderRepository
import com.proyecto.myapplicationtinkuy.model.order.OrderSourceType
import com.proyecto.myapplicationtinkuy.model.order.OrderStatus
import com.proyecto.myapplicationtinkuy.model.order.ShopOrderItem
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
class RoomOrderRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun checkoutIsIdempotentAndOrdersSurviveReopeningWithAccountIsolation() = runBlocking {
        val name = "checkout-" + UUID.randomUUID() + ".db"
        val items = listOf(ShopOrderItem(Product.Alpaca, 2, 80), ShopOrderItem(Product.Coffee, 1))
        try {
            val order = withDatabase(name) { database ->
                val repo = RoomOrderRepository(database)
                val first = async { repo.createPending("buyer-a", "checkout-1", items) }
                val retry = async { repo.createPending("buyer-a", "checkout-1", items) }
                val saved = first.await()
                assertEquals(saved.id, retry.await().id)
                UUID.fromString(saved.id) // el ID es un UUID de texto
                assertEquals(OrderStatus.PENDING, saved.status)
                assertNotEquals(saved.id, repo.createPending("buyer-b", "checkout-1", items).id)
                saved
            }
            withDatabase(name) { database ->
                val repo = RoomOrderRepository(database)
                val saved = repo.observeByOwner("buyer-a").first().single()
                assertEquals(order, saved)
                assertEquals(188, saved.total)
                assertTrue(repo.observeByOwner("buyer-c").first().isEmpty())
            }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }

    @Test
    fun createRecordsBuyerProducerAndSourceAndIsIdempotentPerSource() = runBlocking {
        val name = "source-" + UUID.randomUUID() + ".db"
        val items = listOf(ShopOrderItem(Product.Retablo, 1, unitPrice = 95))
        try {
            withDatabase(name) { database ->
                val repo = RoomOrderRepository(database)
                val proposal = repo.create("buyer-a", "producer-1", OrderSourceType.PROPOSAL, "proposal-9", items)
                assertEquals("buyer-a", proposal.buyerId)
                assertEquals("producer-1", proposal.producerId)
                assertEquals(OrderSourceType.PROPOSAL, proposal.sourceType)
                assertEquals("proposal-9", proposal.sourceId)

                // Mismo comprador + origen + id: devuelve el mismo pedido.
                assertEquals(proposal.id, repo.create("buyer-a", "producer-1", OrderSourceType.PROPOSAL, "proposal-9", items).id)
                // Otro tipo de origen con el mismo id, u otro comprador: son pedidos distintos.
                assertNotEquals(proposal.id, repo.create("buyer-a", "producer-1", OrderSourceType.CART, "proposal-9", items).id)
                assertNotEquals(proposal.id, repo.create("buyer-b", "producer-1", OrderSourceType.PROPOSAL, "proposal-9", items).id)

                assertEquals(2, repo.observeByOwner("buyer-a").first().size)
            }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }

    @Test
    fun migrationKeepsExistingProductsAndEnablesOrders() = runBlocking {
        val name = "room-v1-" + UUID.randomUUID() + ".db"
        try {
            context.openOrCreateDatabase(name, 0, null).use { oldDatabase ->
                oldDatabase.execSQL("""
                    CREATE TABLE products (
                        id TEXT NOT NULL PRIMARY KEY,
                        title TEXT NOT NULL,
                        producer TEXT NOT NULL,
                        region TEXT NOT NULL,
                        unitPrice INTEGER NOT NULL,
                        category TEXT,
                        description TEXT NOT NULL,
                        photoName TEXT NOT NULL
                    )
                """.trimIndent())
                oldDatabase.execSQL("INSERT INTO products VALUES ('Alpaca','Tejido','Artesana','Cusco',85,'Textiles','','Alpaca')")
                oldDatabase.version = 1
            }
            withDatabase(name) { database ->
                assertEquals("Tejido", database.productDao().getById("Alpaca")?.title)
                val orders = RoomOrderRepository(database)
                orders.createPending("buyer-a", "migrated", listOf(ShopOrderItem(Product.Alpaca, 1)))
                assertEquals(85, orders.observeByOwner("buyer-a").first().single().total)
                assertEquals(1, database.productDao().count())
            }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }

    private suspend fun <T> withDatabase(name: String, test: suspend (AppDatabase) -> T): T {
        val database = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4, AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7)
            .build()
        return try {
            test(database)
        } finally {
            database.close()
        }
    }
}
