package com.proyecto.myapplicationtinkuy

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.proyecto.myapplicationtinkuy.data.MarketplaceRepositories
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.local.entity.QuoteEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.ProposalEntity
import com.proyecto.myapplicationtinkuy.data.mapper.toEntity
import com.proyecto.myapplicationtinkuy.model.order.OrderSourceType
import com.proyecto.myapplicationtinkuy.model.quote.Proposal
import com.proyecto.myapplicationtinkuy.model.quote.ProposalStatus
import com.proyecto.myapplicationtinkuy.sync.SyncStatus
import com.proyecto.myapplicationtinkuy.sync.discardRejectedPurchase
import com.proyecto.myapplicationtinkuy.sync.restoreUnconfirmedProposalAcceptance
import kotlinx.coroutines.async
import com.proyecto.myapplicationtinkuy.data.repository.RoomQuoteRepository
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomQuoteRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    // Comprueba que una cotización se conserve y solo pueda reintentarse desde la cuenta que la creó.
    fun quoteIsPersistentAndRetriesAreScopedToTheOwner() = runBlocking {
        val name = "quotes-" + UUID.randomUUID() + ".db"
        try {
            val saved = withDatabase(name) { database ->
                val repository = RoomQuoteRepository(database.quoteDao(), database.productDao())
                database.productDao().upsertAll(listOf(Product.Alpaca, Product.Ceramic).map {
                    it.toEntity().copy(ownerId = "producer-a")
                })
                val first = repository.save("buyer-a", "quote-1", Product.Alpaca.name, 2, "  Entrega en Cusco  ")
                assertEquals(first, repository.save("buyer-a", "quote-1", Product.Alpaca.name, 2, "Otro texto"))
                repository.save("buyer-b", "quote-1", Product.Ceramic.name, 3, "")
                first
            }

            withDatabase(name) { database ->
                val repository = RoomQuoteRepository(database.quoteDao(), database.productDao())
                assertEquals(listOf(saved), repository.observeByOwner("buyer-a").first())
                assertEquals(2, saved.quantity)
                assertEquals("Entrega en Cusco", saved.note)
                assertEquals(Product.Ceramic.title, repository.observeByOwner("buyer-b").first().single().title)

                val invalid = runCatching {
                    repository.save("buyer-c", "quote-2", Product.Alpaca.name, 0, "")
                }
                assertTrue(invalid.exceptionOrNull() is IllegalArgumentException)
                assertTrue(repository.observeByOwner("buyer-c").first().isEmpty())
            }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }

    @Test
    // Comprueba la recuperación ante fallos de aceptación y que un reintento no duplique el pedido.
    fun proposalAcceptanceRollsBackAndConcurrentRetriesReuseThePendingOrder() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            database.productDao().upsert(Product.Alpaca.toEntity().copy(id = "external-product",
                ownerId = "producer-a", stock = 2, isActive = true))
            database.quoteDao().insert(QuoteEntity(
                "buyer-a", "request-a", "external-product", "Textil", "Productor", 2, "",
                1L, producerId = "producer-a"
            ))
            val repositories = MarketplaceRepositories(database)
            val proposal = Proposal(
                UUID.randomUUID().toString(), "request-a", "buyer-a", "producer-a",
                2550, 5100, 3, "2099-01-01", ProposalStatus.PENDING, 1L, 1L,
                originalUnitPriceCents = 3000
            )
            repositories.proposals.create("producer-a", proposal)
            val sqlite = database.openHelper.writableDatabase
            sqlite.execSQL("""
                CREATE TRIGGER block_order BEFORE INSERT ON orders
                BEGIN SELECT RAISE(ABORT, 'failed to persist test order'); END
            """.trimIndent())
            assertTrue(runCatching { repositories.acceptProposal("buyer-a", proposal.id) }.isFailure)
            assertEquals(ProposalStatus.PENDING, repositories.proposals.observeByBuyer("buyer-a").first().single().status)
            sqlite.execSQL("DROP TRIGGER block_order")

            val first = async { repositories.acceptProposal("buyer-a", proposal.id) }
            val second = async { repositories.acceptProposal("buyer-a", proposal.id) }
            assertEquals(first.await(), second.await())
            val order = repositories.orders.observeByOwner("buyer-a").first().single()
            assertEquals(proposal.id, order.sourceId)
            assertEquals(OrderSourceType.PROPOSAL, order.sourceType)
            assertEquals(SyncStatus.PENDING_CREATE, order.syncStatus)
            assertEquals(5100L, order.totalCents)
            assertEquals(3000L, order.items.single().originalUnitPriceCents)
            assertEquals("external-product", order.items.single().productId)
        } finally {
            database.close()
        }
    }

    @Test
    // Comprueba el límite de stock de la cotización y el reintento después de rechazar una propuesta.
    fun quoteQuantityIsBoundedByCurrentCatalogStockAndRejectedProposalCanBeRetried() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val product = Product.Alpaca.toEntity().copy(id = "limited-product", ownerId = "producer-a",
                stock = 2, isActive = true)
            database.productDao().upsert(product)
            val repository = RoomQuoteRepository(database.quoteDao(), database.productDao())
            assertTrue(runCatching {
                repository.save("buyer-a", "too-many", product.id, 3, "")
            }.isFailure)
            assertTrue(database.quoteDao().find("buyer-a", "too-many") == null)
            repository.save("buyer-a", "fits", product.id, 2, "")

            database.quoteDao().insert(QuoteEntity("buyer-a", "fits-proposal", product.id,
                product.name, "Productor", 2, "", 1L, producerId = "producer-a"))
            database.quoteDao().insert(QuoteEntity("buyer-a", "legacy-too-many", product.id,
                product.name, "Productor", 3, "", 1L, producerId = "producer-a"))
            val repositories = MarketplaceRepositories(database)
            val tooMany = Proposal(UUID.randomUUID().toString(), "legacy-too-many", "buyer-a", "producer-a",
                2400, 7200, 2, "2099-01-01", ProposalStatus.PENDING, 1L, 1L,
                originalUnitPriceCents = 2550)
            assertTrue(runCatching { repositories.proposals.create("producer-a", tooMany) }.isFailure)
            assertTrue(database.proposalDao().find(tooMany.id, "buyer-a") == null)
            val proposal = Proposal(UUID.randomUUID().toString(), "fits-proposal", "buyer-a", "producer-a",
                2400, 4800, 2, "2099-01-01", ProposalStatus.PENDING, 1L, 1L,
                originalUnitPriceCents = 2550)
            repositories.proposals.create("producer-a", proposal)
            repositories.acceptProposal("buyer-a", proposal.id)
            val order = checkNotNull(database.orderDao().findBySource("buyer-a", "PROPOSAL", proposal.id))
            discardRejectedPurchase(database, order, "Stock insuficiente. Disponible: 1.", stillActive = { true })
            assertTrue(database.orderDao().findById(order.order.id) == null)
            val restored = checkNotNull(database.proposalDao().find(proposal.id, "buyer-a"))
            assertEquals("PENDING", restored.status)
            assertEquals("SYNCED", restored.syncStatus)
            assertEquals("Stock insuficiente. Disponible: 1.", restored.lastSyncError)
            assertEquals(2400L, restored.unitPriceCents)
            assertEquals(2550L, restored.originalUnitPriceCents)
            assertEquals(2, database.productDao().getById(product.id)?.stock)

            database.quoteDao().insert(QuoteEntity("buyer-a", "legacy-stuck", product.id,
                product.name, "Productor", 2, "", 2L, producerId = "producer-a"))
            val legacyProposal = proposal.copy(id = UUID.randomUUID().toString(), requestId = "legacy-stuck",
                createdAt = 2L, updatedAt = 2L)
            repositories.proposals.create("producer-a", legacyProposal)
            database.proposalDao().upsert(checkNotNull(database.proposalDao()
                .find(legacyProposal.id, "buyer-a")).copy(syncStatus = "SYNCED"))
            repositories.acceptProposal("buyer-a", legacyProposal.id)
            val legacyDraft = checkNotNull(database.orderDao().findBySource("buyer-a", "PROPOSAL", legacyProposal.id))
            database.orderDao().deleteUnconfirmed(legacyDraft.order.id)
            assertTrue(restoreUnconfirmedProposalAcceptance(database, "buyer-a",
                checkNotNull(database.proposalDao().find(legacyProposal.id, "buyer-a")),
                "No se confirmó la aceptación en Firebase. Puedes volver a intentarlo."))
            val recovered = checkNotNull(database.proposalDao().find(legacyProposal.id, "buyer-a"))
            assertEquals("PENDING", recovered.status)
            assertTrue(recovered.lastSyncError.orEmpty().contains("No se confirmó"))
            assertTrue(database.orderDao().findBySource("buyer-a", "PROPOSAL", legacyProposal.id) == null)
        } finally {
            database.close()
        }
    }

    @Test
    // Comprueba que se muestre una solicitud rechazada por falta de stock y que no se vuelva a enviar sola.
    fun rejectedOverstockQuoteIsVisibleAndNotRetriedAsPending() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val product = Product.Alpaca.toEntity().copy(ownerId = "producer-a", stock = 2)
            database.productDao().upsert(product)
            val repository = RoomQuoteRepository(database.quoteDao(), database.productDao())
            repository.save("buyer-a", "stock-rejected", product.id, 2, "")
            val saved = checkNotNull(database.quoteDao().find("buyer-a", "stock-rejected"))
            database.quoteDao().upsert(saved.copy(status = "REJECTED", syncStatus = "CREATE_REJECTED_STOCK"))
            assertTrue(database.quoteDao().pending("buyer-a").isEmpty())
            assertEquals("CREATE_REJECTED_STOCK",
                repository.observeByOwner("buyer-a").first().single().syncStatus)
        } finally {
            database.close()
        }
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
