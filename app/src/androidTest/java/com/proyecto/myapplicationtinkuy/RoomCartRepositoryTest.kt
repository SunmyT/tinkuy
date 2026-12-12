package com.proyecto.myapplicationtinkuy

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.local.entity.CartEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.CartItemEntity
import com.proyecto.myapplicationtinkuy.data.repository.CartChangedException
import com.proyecto.myapplicationtinkuy.data.repository.RoomCartRepository
import com.proyecto.myapplicationtinkuy.data.repository.RoomOrderRepository
import com.proyecto.myapplicationtinkuy.data.repository.ProductRepositoryImpl
import com.proyecto.myapplicationtinkuy.sync.discardRejectedPurchase
import com.proyecto.myapplicationtinkuy.model.order.OrderStatus
import org.junit.Assert.assertNull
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
    // Comprueba que una compra rechazada libere solo su línea sin cambiar el stock.
    fun rejectedPurchaseUnlocksOnlyItsLineAndKeepsInventory() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val buyer = "buyer-regression"
            val producer = "producer-regression"
            val first = Product.Alpaca.toEntity().copy(ownerId = producer, stock = 15)
            val second = Product.Coffee.toEntity().copy(ownerId = "independent-producer", stock = 8)
            db.productDao().upsertAll(listOf(first, second))
            val cart = RoomCartRepository(db)
            cart.changeQuantity(buyer, first.id, 15)
            val draft = cart.checkout(buyer, cart.observeByOwner(buyer).first().checkoutId)
            db.productDao().upsert(first.copy(stock = 13))
            assertTrue(runCatching { cart.changeQuantity(buyer, first.id, -1) }.isFailure)
            val candidate = checkNotNull(db.orderDao().findById(draft.id))
            discardRejectedPurchase(db, candidate, "Stock insuficiente.", stillActive = { false })
            assertEquals(candidate, db.orderDao().findById(draft.id))
            discardRejectedPurchase(db, candidate, "Stock insuficiente.", stillActive = { true })
            assertNull(db.orderDao().findById(draft.id))
            assertTrue(db.orderDao().eventHistory(draft.id).isEmpty())
            assertEquals(13, db.productDao().getById(first.id)?.stock)
            assertTrue(cart.observeByOwner(buyer).first().checkoutError.orEmpty().contains("Stock insuficiente"))

            db.productDao().upsert(first)
            cart.changeQuantity(buyer, second.id, 1)
            val snapshot = cart.observeByOwner(buyer).first()
            assertEquals(setOf(second.id), snapshot.checkoutProducts)
            assertEquals(setOf(first.id), snapshot.rejectedProducts)
            val independent = cart.checkout(buyer, snapshot.checkoutId)
            assertEquals(second.id, independent.items.single().productId)
            db.productDao().upsert(first.copy(stock = 13))
            assertTrue(runCatching { cart.changeQuantity(buyer, first.id, 1) }.isFailure)
            cart.changeQuantity(buyer, first.id, -1)
            assertEquals(14, cart.observeByOwner(buyer).first().items.first { it.productId == first.id }.quantity)
            cart.changeQuantity(buyer, first.id, -14)
            assertEquals(setOf(second.id), cart.observeByOwner(buyer).first().items.map { it.productId }.toSet())

            val committed = checkNotNull(db.orderDao().findById(independent.id))
            db.orderDao().saveOrder(committed.order.copy(syncStatus = "SYNCED"))
            discardRejectedPurchase(db, committed, "Resultado obsoleto.", stillActive = { true })
            assertEquals("SYNCED", db.orderDao().findById(independent.id)?.order?.syncStatus)
            val canceled = RoomOrderRepository(db).updateStatus(independent.id, OrderStatus.CANCELED, buyer)
            assertEquals(OrderStatus.CANCELED, canceled.status)
        } finally {
            db.close()
        }
    }

    @Test
    // Comprueba que el propietario pueda reactivar un producto sin modificar sus unidades.
    fun ownerCanReactivateWithoutChangingStock() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val product = Product.Alpaca.toEntity().copy(ownerId = "owner", stock = 13, isActive = false)
            db.productDao().upsert(product)
            val repository = ProductRepositoryImpl(db.productDao(), db.categoryDao())
            assertTrue(runCatching { repository.setActive(product.id, "another", true) }.isFailure)
            repository.setActive(product.id, "owner", true)
            val restored = checkNotNull(db.productDao().getById(product.id))
            assertTrue(restored.isActive)
            assertEquals(product.stock, restored.stock)
            assertEquals(product.priceCents, restored.priceCents)
        } finally {
            db.close()
        }
    }

    @Test
    // Comprueba que cada cuenta conserve su carrito y que las líneas sigan allí hasta confirmar la compra.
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
                assertEquals(Product.Alpaca.name, cart.observeByOwner("buyer-a").first().items.single().productId)
                assertEquals(1, RoomOrderRepository(database).observeByOwner("buyer-a").first().size)
            }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }

    @Test
    // Comprueba que el carrito use el catálogo guardado y conserve la referencia de la foto de Cloudinary.
    fun commercialCartDoesNotSeedOrExposeWireframeProductsAndKeepsCloudPhotoMetadata() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val products = ProductRepositoryImpl(database.productDao(), database.categoryDao())
            assertTrue(products.observeActive().first().isEmpty())
            assertEquals(0, database.productDao().count())

            val buyer = "cart-photo-buyer"
            val fake = Product.Alpaca.toEntity()
            database.productDao().upsert(fake)
            database.cartDao().insertCart(CartEntity(buyer, "cart:legacy"))
            database.cartDao().upsertItem(CartItemEntity(buyer, fake.id, 1, "legacy-line", 1, "SYNCED"))
            val fakeCart = RoomCartRepository(database).observeByOwner(buyer).first()
            assertTrue(fakeCart.items.isEmpty())
            assertEquals(1, database.cartDao().findByOwner(buyer)?.items?.size)

            val photoUrl = "https://res.cloudinary.com/tinkuy/image/upload/test.png"
            val real = Product.Coffee.toEntity().copy(
                id = "product-cloud-photo", ownerId = "producer-real", producer = "Productora Andina",
                imagePath = photoUrl, stock = 4
            )
            database.productDao().upsert(real)
            val cart = RoomCartRepository(database)
            cart.changeQuantity(buyer, real.id, 2)
            val snapshot = cart.observeByOwner(buyer).first()
            assertEquals(setOf(real.id), snapshot.items.map { it.productId }.toSet())
            assertEquals(photoUrl, snapshot.productDetails.getValue(real.id).imagePath)
            assertEquals("", snapshot.productDetails.getValue(real.id).producer)
            assertEquals(2L * real.priceCents, snapshot.cart?.totalCents)

            cart.changeQuantity(buyer, real.id, -1)
            assertEquals(1, cart.observeByOwner(buyer).first().items.single().quantity)
            cart.changeQuantity(buyer, real.id, -1)
            assertTrue(cart.observeByOwner(buyer).first().items.isEmpty())
            assertEquals("PENDING_DELETE", database.cartDao().findByOwner(buyer)?.items
                ?.first { it.productId == real.id }?.syncStatus)
            assertTrue(database.cartDao().findByOwner(buyer)?.items.orEmpty().any { it.productId == fake.id })
        } finally {
            database.close()
        }
    }

    @Test
    // Comprueba que se cree un solo pedido por productor y que un reintento devuelva los mismos pedidos.
    fun checkoutCreatesOneOrderPerProducerAndRetriesStable() = runBlocking {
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
            val orders = RoomOrderRepository(database)
            val grouped = orders.observeByOwner("buyer-a").first().associateBy { it.producerId }
            assertEquals(setOf("producer-a", "producer-b"), grouped.keys)
            assertEquals(setOf(Product.Alpaca.name, Product.Ceramic.name),
                grouped.getValue("producer-a").items.map { it.productId }.toSet())
            assertEquals(Product.Coffee.name, grouped.getValue("producer-b").items.single().productId)
            assertEquals(16500L, grouped.getValue("producer-a").totalCents)
            assertEquals(first.id, cart.checkout("buyer-a", initial.checkoutId).id)
            val pending = cart.observeByOwner("buyer-a").first()
            assertEquals(3, pending.items.size)
            assertEquals(pending.items.map { it.productId }.toSet(), pending.pendingProducts)
            assertTrue(runCatching { cart.changeQuantity("buyer-a", Product.Ceramic.name, -1) }.isFailure)
            assertEquals(2, orders.observeByOwner("buyer-a").first().size)
        } finally {
            database.close()
        }
    }

    @Test
    // Comprueba que una confirmación procese diez productores y conserve el grupo que supera el límite.
    fun aSingleConfirmationQueuesTenProducersAndKeepsTheOversizedGroupInTheCart() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val buyer = "buyer-scale"
            val cart = RoomCartRepository(database)
            val limit = com.proyecto.myapplicationtinkuy.model.order.MAX_CART_ORDER_LINES
            val products = (0 until limit + 9).map { index ->
                Product.Alpaca.toEntity().copy(
                    id = "scale-$index",
                    ownerId = if (index < limit) "producer-0" else "producer-${index - limit + 1}",
                    priceCents = 1000
                )
            }
            val oversized = (0..limit).map { index ->
                products.first().copy(id = "oversized-$index", ownerId = "producer-oversized")
            }
            database.productDao().upsertAll(products + oversized)
            for (product in products + oversized) cart.changeQuantity(buyer, product.id, 2)
            val initial = cart.observeByOwner(buyer).first()
            assertEquals(products.map { it.id }.toSet(), initial.checkoutProducts)
            assertEquals(1, initial.oversizedProducerGroups)
            cart.checkout(buyer, initial.checkoutId)
            val orders = RoomOrderRepository(database).observeByOwner(buyer).first()
            assertEquals(10, orders.size)
            val largest = orders.single { it.producerId == "producer-0" }
            assertEquals(limit, largest.items.size)
            assertEquals(limit * 2000L, largest.totalCents)
            val staged = cart.observeByOwner(buyer).first()
            assertEquals(products.size, staged.pendingProducts.size)
            assertTrue(staged.items.map { it.productId }.containsAll(oversized.map { it.id }))
            cart.checkout(buyer, initial.checkoutId)
            assertEquals(10, RoomOrderRepository(database).observeByOwner(buyer).first().size)
        } finally {
            database.close()
        }
    }

    @Test
    // Comprueba que un fallo al guardar el evento revierta la creación local del pedido.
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

    // Abre una base de prueba, ejecuta el caso y cierra la base al terminar.
    private suspend fun <T> withDatabase(name: String, test: suspend (AppDatabase) -> T): T {
        val database = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        return try {
            test(database)
        } finally {
            database.close()
        }
    }
}
