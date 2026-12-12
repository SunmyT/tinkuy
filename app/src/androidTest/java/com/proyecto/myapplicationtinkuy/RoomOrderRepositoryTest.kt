package com.proyecto.myapplicationtinkuy

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.repository.RoomOrderRepository
import com.proyecto.myapplicationtinkuy.model.order.InvalidOrderTransitionException
import com.proyecto.myapplicationtinkuy.model.order.OrderSourceType
import com.proyecto.myapplicationtinkuy.model.order.OrderStatus
import com.proyecto.myapplicationtinkuy.sync.SyncStatus
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomOrderRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    // Comprueba que los pedidos sobrevivan al reabrir Room y que repetir una compra no cree otro pedido.
    fun checkoutIsIdempotentAndOrdersSurviveReopeningWithAccountIsolation() = runBlocking {
        val name = "checkout-" + UUID.randomUUID() + ".db"
        val items = listOf(Product.Alpaca.line(2, 80), Product.Coffee.line(1))
        try {
            val order = withDatabase(name) { database ->
                val repo = RoomOrderRepository(database)
                val first = async { repo.create("buyer-a", "producer-1", com.proyecto.myapplicationtinkuy.model.order.OrderSourceType.CART, "checkout-1", items) }
                val retry = async { repo.create("buyer-a", "producer-1", com.proyecto.myapplicationtinkuy.model.order.OrderSourceType.CART, "checkout-1", items) }
                val saved = first.await()
                assertEquals(saved.id, retry.await().id)
                UUID.fromString(saved.id) // el ID es un UUID de texto
                assertEquals(OrderStatus.PENDING, saved.status)
                assertNotEquals(saved.id, repo.create("buyer-b", "producer-1",
                    com.proyecto.myapplicationtinkuy.model.order.OrderSourceType.CART, "checkout-1", items).id)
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
    // Comprueba que la compra conserve sus participantes y se identifique por su origen.
    fun createRecordsBuyerProducerAndSourceAndIsIdempotentPerSource() = runBlocking {
        val name = "source-" + UUID.randomUUID() + ".db"
        val items = listOf(Product.Retablo.line(1, unitPrice = 95))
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
    // Comprueba los cambios de estado válidos y los eventos guardados para cada cambio.
    fun statusChangesFollowTheAllowedTransitionsAndLeaveAnAuditTrail() = runBlocking {
        val name = "status-" + UUID.randomUUID() + ".db"
        try {
            withDatabase(name) { database ->
                val repo = RoomOrderRepository(database)
                val order = repo.create("buyer-a", "producer-1", com.proyecto.myapplicationtinkuy.model.order.OrderSourceType.CART,
                    "checkout-1", listOf(Product.Coffee.line(1)))
                assertEquals(OrderStatus.PENDING, order.status)
                assertEquals(SyncStatus.PENDING_CREATE, order.syncStatus)
                database.orderDao().updateStatus(order.id, order.status.name, SyncStatus.SYNCED.name)

                try {
                    repo.updateStatus(order.id, OrderStatus.DELIVERED, "producer-1")
                    fail("PENDING no puede pasar directamente a DELIVERED")
                } catch (expected: InvalidOrderTransitionException) {
                    assertEquals(OrderStatus.PENDING, expected.from)
                }
                assertEquals(OrderStatus.PENDING, repo.observeByOwner("buyer-a").first().single().status)

                var current = order
                listOf(OrderStatus.CONFIRMED, OrderStatus.IN_PRODUCTION, OrderStatus.SHIPPED, OrderStatus.DELIVERED)
                    .forEach { next ->
                        current = repo.updateStatus(order.id, next,
                            if (next == OrderStatus.DELIVERED) "buyer-a" else "producer-1")
                        assertEquals(SyncStatus.PENDING_UPDATE, current.syncStatus)
                        database.orderDao().updateStatus(order.id, current.status.name, SyncStatus.SYNCED.name)
                    }
                assertEquals(OrderStatus.DELIVERED, current.status)

                val events = repo.observeEvents(order.id).first()
                assertEquals(
                    listOf(null, OrderStatus.PENDING, OrderStatus.CONFIRMED, OrderStatus.IN_PRODUCTION, OrderStatus.SHIPPED),
                    events.map { it.from }
                )
                assertEquals(OrderStatus.DELIVERED, events.last().to)
                assertEquals("buyer-a", events.last().actorId)
                assertEquals("buyer-a", events.first().actorId)

                try {
                    repo.updateStatus(order.id, OrderStatus.CANCELED, "buyer-a")
                    fail("Un pedido entregado no se puede cancelar")
                } catch (expected: InvalidOrderTransitionException) {
                    assertEquals(OrderStatus.DELIVERED, expected.from)
                }
                assertEquals(5, repo.observeEvents(order.id).first().size) // el intento fallido no deja evento
            }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }

    @Test
    // Comprueba que un cambio de estado de un pedido sincronizado se marque como pendiente de envío.
    fun anOrderAlreadySyncedBecomesPendingUpdateWhenItsStatusChanges() = runBlocking {
        val name = "synced-" + UUID.randomUUID() + ".db"
        try {
            withDatabase(name) { database ->
                val repo = RoomOrderRepository(database)
                val order = repo.create("buyer-a", "producer-1", com.proyecto.myapplicationtinkuy.model.order.OrderSourceType.CART,
                    "checkout-1", listOf(Product.Coffee.line(1)))
                database.orderDao().updateStatus(order.id, OrderStatus.PENDING.name, SyncStatus.SYNCED.name)

                val updated = repo.updateStatus(order.id, OrderStatus.CANCELED, "buyer-a")
                assertEquals(SyncStatus.PENDING_UPDATE, updated.syncStatus)
            }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }

    @Test
    // Comprueba que actualizar un pedido que no existe no cree datos.
    fun updatingAnUnknownOrderFailsWithoutCreatingAnything() = runBlocking {
        val name = "unknown-" + UUID.randomUUID() + ".db"
        try {
            withDatabase(name) { database ->
                val repo = RoomOrderRepository(database)
                try {
                    repo.updateStatus("does-not-exist", OrderStatus.CONFIRMED, "producer-1")
                    fail("Debe fallar si el pedido no existe")
                } catch (expected: NoSuchElementException) {
                    assertNull(database.orderDao().findById("does-not-exist"))
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }

    @Test
    // Comprueba que Room conserve los productos al actualizar un esquema antiguo y permita usar pedidos.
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
                assertEquals("Tejido", database.productDao().getById("Alpaca")?.name)
                val orders = RoomOrderRepository(database)
                orders.create("buyer-a", "producer-1", com.proyecto.myapplicationtinkuy.model.order.OrderSourceType.CART,
                    "migrated", listOf(Product.Alpaca.line(1)))
                assertEquals(85, orders.observeByOwner("buyer-a").first().single().total)
                assertEquals(1, database.productDao().count())
            }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }

    // Abre una base de prueba, ejecuta el caso y cierra la base al terminar.
    private suspend fun <T> withDatabase(name: String, test: suspend (AppDatabase) -> T): T {
        val database = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(
                AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7,
                AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9, AppDatabase.MIGRATION_9_10,
                AppDatabase.MIGRATION_10_11, AppDatabase.MIGRATION_11_12, AppDatabase.MIGRATION_4_12, AppDatabase.MIGRATION_12_13,
                AppDatabase.MIGRATION_13_14, AppDatabase.MIGRATION_14_15, AppDatabase.MIGRATION_15_16
            )
            .build()
        return try {
            test(database)
        } finally {
            database.close()
        }
    }
}
