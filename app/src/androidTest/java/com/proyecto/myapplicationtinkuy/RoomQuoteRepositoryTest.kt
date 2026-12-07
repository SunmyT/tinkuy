package com.proyecto.myapplicationtinkuy

import androidx.room.Room
import com.proyecto.myapplicationtinkuy.data.mapper.toEntity
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.proyecto.myapplicationtinkuy.data.MarketplaceRepositories
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.local.entity.QuoteEntity
import com.proyecto.myapplicationtinkuy.model.order.OrderSourceType
import com.proyecto.myapplicationtinkuy.model.quote.Proposal
import com.proyecto.myapplicationtinkuy.model.quote.ProposalStatus
import com.proyecto.myapplicationtinkuy.sync.SyncStatus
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
    fun proposalAcceptanceRollsBackAndConcurrentRetriesReuseThePendingOrder() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            database.quoteDao().insert(QuoteEntity(
                "buyer-a", "request-a", "external-product", "Textil", "Productor", 2, "",
                1L, producerId = "producer-a"
            ))
            val repositories = MarketplaceRepositories(database)
            val proposal = Proposal(
                UUID.randomUUID().toString(), "request-a", "buyer-a", "producer-a",
                2550, 5100, 3, "2099-01-01", ProposalStatus.PENDING, 1L, 1L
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
            assertEquals("external-product", order.items.single().productId)
        } finally {
            database.close()
        }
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
