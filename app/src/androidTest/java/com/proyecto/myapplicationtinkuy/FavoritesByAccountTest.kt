package com.proyecto.myapplicationtinkuy

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.mapper.toCatalogProduct
import com.proyecto.myapplicationtinkuy.data.repository.ProductRepositoryImpl
import com.proyecto.myapplicationtinkuy.data.repository.RoomBuyerRepository
import com.proyecto.myapplicationtinkuy.model.catalog.ProductDraft
import com.proyecto.myapplicationtinkuy.model.catalog.visibleFavorites
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Favoritos solo en Room, separados por cuenta, junto con el catálogo real. */
@RunWith(AndroidJUnit4::class)
class FavoritesByAccountTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private val draft = ProductDraft(
        ownerId = "owner-1", categoryId = "textiles", name = "Chullo", description = "Tejido a mano",
        priceCents = 4500, stock = 3, unit = "unidad"
    )

    @Test
    // Comprueba que cada cuenta vea únicamente sus propios favoritos.
    fun eachAccountSeesOnlyItsOwnFavorites() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val products = ProductRepositoryImpl(database.productDao(), database.categoryDao())
            val buyers = RoomBuyerRepository(database.buyerDao())
            val first = products.create(draft)
            val second = products.create(draft.copy(name = "Manta"))

            buyers.setFavorite("buyer-a", first, true)
            buyers.setFavorite("buyer-b", second, true)

            val catalog = products.observeActive().first().map { it.toCatalogProduct() }
            assertEquals(listOf(first), catalog.visibleFavorites(buyers.observeFavoriteIds("buyer-a").first()).map { it.id })
            assertEquals(listOf(second), catalog.visibleFavorites(buyers.observeFavoriteIds("buyer-b").first()).map { it.id })
        } finally {
            database.close()
        }
    }

    @Test
    // Comprueba que desactivar un producto lo oculte de favoritos sin borrar la selección guardada.
    fun deactivatingAProductHidesItFromFavoritesButKeepsTheSavedRow() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val products = ProductRepositoryImpl(database.productDao(), database.categoryDao())
            val buyers = RoomBuyerRepository(database.buyerDao())
            val id = products.create(draft)
            buyers.setFavorite("buyer-a", id, true)

            products.deactivate(id, "owner-1")

            val catalog = products.observeActive().first().map { it.toCatalogProduct() }
            val saved = buyers.observeFavoriteIds("buyer-a").first()
            assertTrue(catalog.visibleFavorites(saved).isEmpty())
            assertEquals(setOf(id), saved)
        } finally {
            database.close()
        }
    }
}
