package com.proyecto.myapplicationtinkuy

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.repository.ProductRepositoryImpl
import com.proyecto.myapplicationtinkuy.model.catalog.ProductDraft
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/** Crear, editar y desactivar productos contra Room real (en memoria). */
@RunWith(AndroidJUnit4::class)
class ProductManagementTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private val draft = ProductDraft(
        ownerId = "owner-1", categoryId = "textiles", name = "Chullo", description = "Tejido a mano",
        priceCents = 4500, stock = 3, unit = "unidad"
    )

    private fun withRepository(block: suspend (ProductRepositoryImpl) -> Unit) = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            block(ProductRepositoryImpl(database.productDao(), database.categoryDao()))
        } finally {
            database.close()
        }
    }

    @Test
    fun aCreatedProductIsActiveAndAppearsInTheCatalog() = withRepository { repository ->
        val id = repository.create(draft)

        val saved = repository.getById(id)
        assertNotNull(saved)
        assertTrue(saved!!.isActive)
        assertEquals(4500L, saved.priceCents)
        assertTrue(repository.observeActive().first().any { it.id == id })
    }

    @Test
    fun editingChangesTheFieldsAndKeepsTheId() = withRepository { repository ->
        val id = repository.create(draft)
        repository.update(id, draft.copy(name = "Chullo andino", priceCents = 5000, stock = 10))

        val saved = repository.getById(id)!!
        assertEquals("Chullo andino", saved.name)
        assertEquals(5000L, saved.priceCents)
        assertEquals(10, saved.stock)
        assertEquals(1, repository.observeActive().first().count { it.id == id })
    }

    @Test
    fun deactivatingHidesTheProductButKeepsTheRow() = withRepository { repository ->
        val id = repository.create(draft)
        repository.deactivate(id, draft.ownerId)

        assertFalse(repository.getById(id)!!.isActive)
        assertTrue(repository.observeActive().first().none { it.id == id })
        assertTrue(repository.observeAll().first().any { it.id == id })
    }

    @Test
    fun editingAnInactiveProductDoesNotReactivateIt() = withRepository { repository ->
        val id = repository.create(draft)
        repository.deactivate(id, draft.ownerId)
        repository.update(id, draft.copy(name = "Otro nombre"))

        assertFalse(repository.getById(id)!!.isActive)
    }

    @Test
    fun invalidDataAndUnknownIdsAreRejected() = withRepository { repository ->
        try {
            repository.create(draft.copy(priceCents = 0))
            fail("debía rechazar el precio 0")
        } catch (expected: IllegalArgumentException) {
        }
        try {
            repository.deactivate("no-existe", draft.ownerId)
            fail("debía rechazar un id inexistente")
        } catch (expected: IllegalArgumentException) {
        }
        assertNull(repository.getById("no-existe"))
    }
}
