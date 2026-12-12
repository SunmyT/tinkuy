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

    // Abre una base de prueba, ejecuta el caso y cierra la base al terminar.
    private fun withRepository(block: suspend (ProductRepositoryImpl) -> Unit) = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            block(ProductRepositoryImpl(database.productDao(), database.categoryDao()))
        } finally {
            database.close()
        }
    }

    @Test
    // Comprueba que un producto nuevo quede activo y aparezca en el catálogo.
    fun aCreatedProductIsActiveAndAppearsInTheCatalog() = withRepository { repository ->
        val id = repository.create(draft)

        val saved = repository.getById(id)
        assertNotNull(saved)
        assertTrue(saved!!.isActive)
        assertEquals(4500L, saved.priceCents)
        assertTrue(repository.observeActive().first().any { it.id == id })
    }

    @Test
    // Comprueba que editar un producto cambie sus datos y conserve su identificador.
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
    // Comprueba que desactivar un producto lo oculte sin borrar su registro.
    fun deactivatingHidesTheProductButKeepsTheRow() = withRepository { repository ->
        val id = repository.create(draft)
        repository.deactivate(id, draft.ownerId)

        assertFalse(repository.getById(id)!!.isActive)
        assertTrue(repository.observeActive().first().none { it.id == id })
        assertTrue(repository.observeAll().first().any { it.id == id })
    }

    @Test
    // Comprueba que editar un producto inactivo no lo vuelva a publicar.
    fun editingAnInactiveProductDoesNotReactivateIt() = withRepository { repository ->
        val id = repository.create(draft)
        repository.deactivate(id, draft.ownerId)
        repository.update(id, draft.copy(name = "Otro nombre"))

        assertFalse(repository.getById(id)!!.isActive)
    }

    @Test
    // Comprueba el rechazo de datos inválidos y de productos que no existen.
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
