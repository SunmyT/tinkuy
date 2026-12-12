package com.proyecto.myapplicationtinkuy

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.local.entity.ProductEntity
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

    // Espera a que el catálogo termine de cargar para comprobar su estado.
    private suspend fun ProductViewModel.settled(): ProductUiState =
        withTimeout(5_000) { uiState.first { it !is ProductUiState.Loading } }

    @Test
    // Comprueba que el catálogo muestre solo productos publicados y categorías oficiales.
    fun theCatalogReadsOnlyPublishedProductsAndOfficialCategories() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val repository = ProductRepositoryImpl(database.productDao(), database.categoryDao())
            database.categoryDao().upsertAll(fixtureCategories())
            database.productDao().upsertAll(fixtureProducts())
            val state = ProductViewModel(repository).settled()

            assertTrue(state is ProductUiState.Content)
            assertEquals(Product.entries.size, (state as ProductUiState.Content).products.size)
            assertEquals(
                fixtureCategories().map { it.toCatalogCategory() }.sortedBy { it.name },
                repository.observeCategories().first()
            )
        } finally {
            database.close()
        }
    }

    @Test
    // Comprueba que el ViewModel distinga un catálogo vacío de un error al cargar.
    fun anEmptyCatalogIsReportedAsEmpty() = runBlocking {
        val state = ProductViewModel(FakeProductRepository(items = emptyList())).settled()
        assertEquals(ProductUiState.Empty, state)
    }

    @Test
    // Comprueba que un fallo al cargar se pueda recuperar mediante un reintento.
    fun aFailureShowsAnErrorAndRetryRecovers() = runBlocking {
        val repository = FakeProductRepository(loadFails = true)
        val viewModel = ProductViewModel(repository)
        assertTrue(viewModel.settled() is ProductUiState.Error)

        repository.loadFails = false
        viewModel.retry()
        val recovered = withTimeout(5_000) { viewModel.uiState.first { it is ProductUiState.Content } }
        assertEquals(Product.entries.size, (recovered as ProductUiState.Content).products.size)
    }

    private class FakeProductRepository(
        var loadFails: Boolean = false,
        private val items: List<ProductEntity> = fixtureProducts()
    ) : ProductRepository {
        // Observa los registros de la tabla local correspondiente.
        override fun observeAll(): Flow<List<ProductEntity>> = flowOf(items)
        // Observa los productos activos en Room.
        override fun observeActive(): Flow<List<ProductEntity>> = kotlinx.coroutines.flow.flow {
            if (loadFails) error("fallo simulado")
            emit(items.filter { it.isActive })
        }
        // Observa las categorías que usa el catálogo para clasificar los productos.
        override fun observeCategories(): Flow<List<CatalogCategory>> = flowOf(emptyList())
        // Busca localmente el registro que corresponde a ese identificador.
        override suspend fun getById(id: String): ProductEntity? = items.firstOrNull { it.id == id }
        // Guarda un pedido a partir de las líneas seleccionadas para la compra.
        override suspend fun create(draft: ProductDraft): String = error("no se usa")
        // Edita el registro existente con los cambios recibidos.
        override suspend fun update(id: String, draft: ProductDraft) = error("no se usa")
        // Cambia la visibilidad del producto sin modificar su stock.
        override suspend fun setActive(id: String, ownerId: String, active: Boolean) = error("no se usa")
    }
}
