package com.proyecto.myapplicationtinkuy

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.proyecto.myapplicationtinkuy.data.MarketplaceRepositories
import com.proyecto.myapplicationtinkuy.data.auth.AuthRepository
import com.proyecto.myapplicationtinkuy.data.auth.AuthUser
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.ui.auth.AuthViewModel
import com.proyecto.myapplicationtinkuy.ui.theme.MyApplicationTinkuyTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MarketplacePersistenceTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var database: AppDatabase

    @After
    // Cierra la base de prueba y libera sus recursos.
    fun closeDatabase() {
        if (::database.isInitialized) database.close()
    }

    @Test
    // Comprueba que favoritos, cotizaciones, perfil y compra pendiente se guarden para la misma cuenta.
    fun favoritesQuotesProfileAndCheckoutUseTheSameAccountDatabase() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val repositories = MarketplaceRepositories(database)
        val productId = java.util.UUID.randomUUID().toString()
        runBlocking {
            database.categoryDao().upsertAll(fixtureCategories())
            database.productDao().upsert(Product.Coffee.toEntity().copy(id = productId, ownerId = "producer-a"))
        }
        val auth = AuthViewModel(SignedInTestAccount(), repositories.buyer)
        compose.setContent {
            MyApplicationTinkuyTheme(darkTheme = false) { TinkuyApp(repositories, auth) }
        }

        compose.onNodeWithContentDescription("Catálogo").performClick()
        waitFor(hasText(Product.Coffee.title))
        compose.onNodeWithText(Product.Coffee.title).performScrollTo().performClick()
        waitFor(hasContentDescription("Guardar en favoritos") and isEnabled())
        compose.onNodeWithContentDescription("Guardar en favoritos").performClick()
        waitFor(hasContentDescription("Quitar de favoritos"))
        compose.onNodeWithText("Cotizar").performClick()
        compose.onNodeWithText("Guardar solicitud").performScrollTo().performClick()
        waitFor(hasText("Solicitud guardada"))
        compose.onNodeWithText("Ver mis cotizaciones").performClick()
        waitFor(hasText(Product.Coffee.title))

        compose.onNodeWithContentDescription("Perfil").performClick()
        compose.onNodeWithText("Mi cuenta").performScrollTo().performClick()
        waitFor(hasText("Editar") and isEnabled())
        compose.onNodeWithText("Editar").performClick()
        compose.onNodeWithText("Nombre completo").performScrollTo().performTextReplacement("Rosa Quispe")
        compose.onNodeWithText("Guardar cambios").performScrollTo().performClick()
        waitFor(hasText("Tus cambios se guardaron en este dispositivo."))

        runBlocking { repositories.cart.changeQuantity(OWNER, productId, 1) }
        compose.onNodeWithContentDescription("Carrito").performClick()
        waitFor(hasText("Confirmar compra"))
        compose.onNodeWithText("Confirmar compra").performClick()
        waitFor(hasText("Compra pendiente de confirmación del servidor"))

        runBlocking {
            assertEquals(setOf(productId), repositories.buyer.observeFavoriteIds(OWNER).first())
            assertEquals(1, repositories.quotes.observeByOwner(OWNER).first().single().quantity)
            assertEquals("Rosa Quispe", repositories.buyer.observeProfile(OWNER).first()?.name)
            assertEquals(1, repositories.cart.observeByOwner(OWNER).first().items.size)
            assertEquals(com.proyecto.myapplicationtinkuy.sync.SyncStatus.PENDING_CREATE,
                repositories.orders.observeByOwner(OWNER).first().single().syncStatus)
        }
    }

    // Espera a que aparezca el elemento que cumple la condición indicada.
    private fun waitFor(matcher: SemanticsMatcher) {
        compose.waitUntil(15_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private class SignedInTestAccount : AuthRepository {
        override val currentUser = AuthUser(OWNER, "Rosa", "rosa@example.test", true)
        override val session = kotlinx.coroutines.flow.flowOf(currentUser)
        // Responde al inicio de sesión desde la cuenta simulada.
        override suspend fun login(email: String, password: String) = Result.success(Unit)
        // Devuelve el UID de la cuenta simulada sin crear una cuenta remota.
        override suspend fun register(name: String, surname: String, email: String, password: String) = Result.success(OWNER)
        // Simula la solicitud de un correo de recuperación.
        override suspend fun sendPasswordReset(email: String) = Result.success(Unit)
        // Simula la solicitud del correo de verificación.
        override suspend fun sendEmailVerification() = Result.success(Unit)
        // Indica que el correo de la cuenta simulada ya está verificado.
        override suspend fun isEmailVerified() = true
        // Completa el cierre simulado sin contactar a Firebase.
        override fun logout() = Unit
    }

    private companion object {
        const val OWNER = "buyer-mvc-test"
    }
}
