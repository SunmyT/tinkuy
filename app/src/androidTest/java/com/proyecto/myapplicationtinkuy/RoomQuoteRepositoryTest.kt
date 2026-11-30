package com.proyecto.myapplicationtinkuy

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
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
                val repository = RoomQuoteRepository(database.quoteDao())
                val first = repository.save("buyer-a", "quote-1", Product.Alpaca, 2, "  Entrega en Cusco  ")
                assertEquals(first, repository.save("buyer-a", "quote-1", Product.Alpaca, 2, "Otro texto"))
                repository.save("buyer-b", "quote-1", Product.Ceramic, 3, "")
                first
            }

            withDatabase(name) { database ->
                val repository = RoomQuoteRepository(database.quoteDao())
                assertEquals(listOf(saved), repository.observeByOwner("buyer-a").first())
                assertEquals(2, saved.quantity)
                assertEquals("Entrega en Cusco", saved.note)
                assertEquals(Product.Ceramic.title, repository.observeByOwner("buyer-b").first().single().title)

                val invalid = runCatching {
                    repository.save("buyer-c", "quote-2", Product.Alpaca, 0, "")
                }
                assertTrue(invalid.exceptionOrNull() is IllegalArgumentException)
                assertTrue(repository.observeByOwner("buyer-c").first().isEmpty())
            }
        } finally {
            context.deleteDatabase(name)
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
