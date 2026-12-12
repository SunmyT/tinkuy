package com.proyecto.myapplicationtinkuy

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.local.entity.QuoteEntity
import com.proyecto.myapplicationtinkuy.data.repository.ProposalAlreadyRespondedException
import com.proyecto.myapplicationtinkuy.data.repository.RoomProposalRepository
import com.proyecto.myapplicationtinkuy.model.quote.Proposal
import com.proyecto.myapplicationtinkuy.model.quote.ProposalStatus
import java.time.LocalDate
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProposalGuardTest {
    @Test
    // Comprueba que dos respuestas simultáneas no creen propuestas vigentes duplicadas y permite reemplazar una rechazada o vencida.
    fun concurrentLocalWritesAllowOnePendingAndRejectionOrExpiryPermitReplacement() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            var today = LocalDate.of(2026, 12, 8)
            val repository = RoomProposalRepository(database.proposalDao(), today = { today },
                requests = database.quoteDao(), database = database)
            database.productDao().upsert(Product.Alpaca.toEntity().copy(id = "product", ownerId = "seller"))
            database.quoteDao().insert(QuoteEntity(
                "buyer", "request", "product", "Chompa", "Productor", 3, "", 1L, producerId = "seller"
            ))
            val draft = Proposal("one", "request", "buyer", "seller", 4500, 13500, 3,
                today.toString(), ProposalStatus.PENDING, 1L, 1L, originalUnitPriceCents = 5000)
            val attempts = listOf(draft, draft.copy(id = "two")).map { proposal ->
                async { runCatching { repository.create("seller", proposal) } }
            }.awaitAll()
            assertEquals(1, attempts.count { it.isSuccess })
            assertTrue(attempts.single { it.isFailure }.exceptionOrNull() is ProposalAlreadyRespondedException)
            val winner = repository.observeByProducer("seller").first().single()
            assertTrue(runCatching { repository.create("seller", winner) }.isFailure)
            repository.reject("buyer", winner.id)
            repository.create("seller", draft.copy(id = "replacement"))
            today = today.plusDays(1)
            repository.create("seller", draft.copy(id = "after-expiry", validUntil = today.toString()))
            repository.accept("buyer", "after-expiry")
            assertTrue(runCatching {
                repository.create("seller", draft.copy(id = "after-acceptance", validUntil = today.toString()))
            }.exceptionOrNull() is ProposalAlreadyRespondedException)
            assertEquals(3, repository.observeByProducer("seller").first().size)
        } finally {
            database.close()
        }
    }
}
