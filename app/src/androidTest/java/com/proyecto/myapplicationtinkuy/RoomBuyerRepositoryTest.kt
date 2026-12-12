package com.proyecto.myapplicationtinkuy

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.repository.RoomBuyerRepository
import com.proyecto.myapplicationtinkuy.model.buyer.BuyerProfile
import com.proyecto.myapplicationtinkuy.sync.SyncStatus
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomBuyerRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    // Comprueba que el perfil, los favoritos y los descartes persistan solo para la cuenta propietaria.
    fun profileFavoritesAndDismissalsPersistForTheirOwner() = runBlocking {
        val databaseName = "buyers-" + UUID.randomUUID() + ".db"
        val profile = BuyerProfile(
            name = " Ana Ramos ",
            phone = "+51 999 123 456 ",
            department = " Cusco ",
            province = "Calca",
            district = "Pisac"
        )
        val productId = Product.Alpaca.name

        try {
            withRepository(databaseName) { repository ->
                assertNull(repository.observeProfile("buyer-a").first())
                repository.saveProfile("buyer-a", profile)
                val invalid = runCatching { repository.saveProfile("buyer-a", BuyerProfile("  ")) }
                assertTrue(invalid.exceptionOrNull() is IllegalArgumentException)

                repository.setFavorite("buyer-a", productId, true)
                repository.setFavorite("buyer-a", productId, true)
                repository.setFavorite("buyer-b", productId, true)
                repository.dismissProposal("buyer-a", "proposal-1")
            }
            withRepository(databaseName) { repository ->
                assertEquals(profile.normalized(), repository.observeProfile("buyer-a").first())
                val pending = checkNotNull(repository.syncCandidate("buyer-a"))
                assertEquals(SyncStatus.PENDING_CREATE.name, pending.syncStatus)
                assertTrue(!pending.revision.isNullOrBlank())
                assertNull(repository.observeProfile("buyer-b").first())
                assertEquals(setOf("proposal-1"), repository.observeDismissedProposalIds("buyer-a").first())
                assertTrue(repository.observeDismissedProposalIds("buyer-b").first().isEmpty())
                assertEquals(setOf(productId), repository.observeFavoriteIds("buyer-a").first())

                repository.setFavorite("buyer-a", productId, false)
                assertTrue(repository.observeFavoriteIds("buyer-a").first().isEmpty())
                assertEquals(setOf(productId), repository.observeFavoriteIds("buyer-b").first())
            }
        } finally {
            context.deleteDatabase(databaseName)
        }
        Unit
    }

    // Abre una base de prueba, ejecuta el caso y cierra la base al terminar.
    private suspend fun <T> withRepository(
        databaseName: String,
        test: suspend (RoomBuyerRepository) -> T
    ): T {
        val database = Room.databaseBuilder(context, AppDatabase::class.java, databaseName).build()
        return try {
            test(RoomBuyerRepository(database.buyerDao()))
        } finally {
            database.close()
        }
    }
}
