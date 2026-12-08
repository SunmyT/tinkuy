package com.proyecto.myapplicationtinkuy

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.local.entity.ProductEntity
import com.proyecto.myapplicationtinkuy.data.mapper.seedCategories
import com.proyecto.myapplicationtinkuy.data.mapper.seedProducts
import com.proyecto.myapplicationtinkuy.data.mapper.toCatalogCategory
import com.proyecto.myapplicationtinkuy.data.repository.ProductRepository
import com.proyecto.myapplicationtinkuy.data.repository.ProductRepositoryImpl
import com.proyecto.myapplicationtinkuy.model.catalog.CatalogCategory
import com.proyecto.myapplicationtinkuy.model.catalog.ProductDraft
import com.proyecto.myapplicationtinkuy.ui.products.ProductUiState
import com.proyecto.myapplicationtinkuy.ui.products.ProductViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Los estados de carga, vacío, error y reintento del catálogo, sin pasar por Compose. */
@RunWith(AndroidJUnit4::class)
class ProductViewModelTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private suspend fun ProductViewModel.settled(): ProductUiState =
        withTimeout(5_000) { uiState.first { it !is ProductUiState.Loading } }

    @Test
    fun theCatalogLoadsFromRoomAndSeedsCategoriesAndProducts() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val repository = ProductRepositoryImpl(database.productDao(), database.categoryDao())
            val state = ProductViewModel(repository).settled()

            assertTrue(state is ProductUiState.Content)
            assertEquals(Product.entries.size, (state as ProductUiState.Content).products.size)
            assertEquals(
                seedCategories().map { it.toCatalogCategory() }.sortedBy { it.name },
                repository.observeCategories().first()
            )
        } finally {
            database.close()
        }
    }

    @Test
    fun anEmptyCatalogIsReportedAsEmpty() = runBlocking {
        val state = ProductViewModel(FakeProductRepository(items = emptyList())).settled()
        assertEquals(ProductUiState.Empty, state)
    }

    @Test
    fun aFailureShowsAnErrorAndRetryRecovers() = runBlocking {
        val repository = FakeProductRepository(seedFails = true)
        val viewModel = ProductViewModel(repository)
        assertTrue(viewModel.settled() is ProductUiState.Error)

        repository.seedFails = false
        viewModel.retry()
        val recovered = withTimeout(5_000) { viewModel.uiState.first { it is ProductUiState.Content } }
        assertEquals(Product.entries.size, (recovered as ProductUiState.Content).products.size)
    }

    private class FakeProductRepository(
        var seedFails: Boolean = false,
        private val items: List<ProductEntity> = seedProducts()
    ) : ProductRepository {
        override fun observeAll(): Flow<List<ProductEntity>> = flowOf(items)
        override fun observeActive(): Flow<List<ProductEntity>> = flowOf(items.filter { it.isActive })
        override fun observeCategories(): Flow<List<CatalogCategory>> = flowOf(emptyList())
        override suspend fun getById(id: String): ProductEntity? = items.firstOrNull { it.id == id }
        override suspend fun seedIfEmpty() {
            if (seedFails) error("fallo simulado")
        }
        override suspend fun create(draft: ProductDraft): String = error("no se usa")
        override suspend fun update(id: String, draft: ProductDraft) = error("no se usa")
        override suspend fun setActive(id: String, ownerId: String, active: Boolean) = error("no se usa")
    }
}
