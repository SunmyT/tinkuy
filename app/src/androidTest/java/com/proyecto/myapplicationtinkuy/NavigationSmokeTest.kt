package com.proyecto.myapplicationtinkuy

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.proyecto.myapplicationtinkuy.data.MarketplaceRepositories
import com.proyecto.myapplicationtinkuy.data.auth.AuthRepository
import com.proyecto.myapplicationtinkuy.data.auth.AuthUser
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.local.entity.OrderEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.OrderItemEntity
import com.proyecto.myapplicationtinkuy.model.order.OrderStatus
import com.proyecto.myapplicationtinkuy.ui.auth.AuthViewModel
import com.proyecto.myapplicationtinkuy.ui.theme.MyApplicationTinkuyTheme
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationSmokeTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var database: AppDatabase

    @Before
    fun openDatabase() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    }

    @After
    fun closeDatabase() {
        database.close()
    }

    @Test
    fun searchMatchesNamesAndRegionsAcrossTheCatalog() {
        enterMarketplace()
        compose.onNodeWithContentDescription("Buscar productos").performTextInput("ceramica piura")
        compose.onNodeWithContentDescription("Buscar productos").performImeAction()
        compose.onNodeWithText("Cerámica de Chulucanas").assertIsDisplayed()
        compose.onNodeWithText("Tejido de Alpaca").assertDoesNotExist()

        compose.onNodeWithText("Textiles").performClick().assertIsSelected()
        compose.onNodeWithText("No encontramos productos").assertIsDisplayed()
        compose.onNodeWithContentDescription("Borrar búsqueda").performClick()
        compose.onNodeWithText("Tejido de Alpaca").assertIsDisplayed()

        compose.onNodeWithContentDescription("Catálogo").performClick()
        compose.onNodeWithContentDescription("Buscar productos").performTextInput("cafe")
        compose.onNodeWithContentDescription("Buscar productos").performImeAction()
        compose.onNodeWithText("Café peruano en grano").assertIsDisplayed()
        compose.onNodeWithText("Cerámica de Chulucanas").assertDoesNotExist()
    }

    @Test
    fun ordersFilterByStatusAndShowTheSelectedOrder() {
        runBlocking {
            // Del más antiguo al más reciente: la lista muestra primero el último insertado.
            seedOrder("A0156154", OrderStatus.IN_PRODUCTION, Product.Sheep)
            seedOrder("A0156155", OrderStatus.DELIVERED, Product.Ceramic)
            seedOrder("A0156156", OrderStatus.PENDING, Product.Alpaca)
        }
        enterMarketplace()
        compose.onNodeWithContentDescription("Perfil").performClick()
        compose.onNodeWithText("Mis pedidos").performScrollTo().performClick()
        waitForText("Pedido #A0156156")

        compose.onNodeWithText("Pendientes").performClick().assertIsSelected()
        compose.onNodeWithText("Pedido #A0156156").assertIsDisplayed()
        compose.onNodeWithText("Pedido #A0156155").assertDoesNotExist()

        compose.onNodeWithText("Entregados").performClick().assertIsSelected()
        compose.onNodeWithText("Pedido #A0156155").assertIsDisplayed()
        compose.onNodeWithText("Pedido #A0156156").assertDoesNotExist()

        compose.onNodeWithText("En curso").performClick().assertIsSelected()
        compose.onNodeWithText("Pedido #A0156154").performClick()
        compose.onNodeWithText("Seguimiento").assertIsDisplayed()
        compose.onNodeWithText("Tejido de Oveja").assertExists()

        pressBack()
        compose.onNodeWithText("En curso").assertIsSelected()
        compose.onNodeWithText("Todos").performClick().assertIsSelected()
        compose.onNodeWithText("Pedido #A0156156").assertExists()
        compose.onNodeWithText("Pedido #A0156155").assertExists()
    }

    @Test
    fun notificationPreferenceSurvivesLeavingTheScreen() {
        enterMarketplace()
        compose.onNodeWithContentDescription("Notificaciones").performClick()
        val preference = compose.onNodeWithText("Cambios en mis pedidos")
        val initial = preference.fetchSemanticsNode().config[SemanticsProperties.ToggleableState]
        val updated = if (initial == ToggleableState.On) ToggleableState.Off else ToggleableState.On
        preference.performClick()
        try {
            compose.onNodeWithContentDescription("Volver").performClick()
            compose.onNodeWithContentDescription("Notificaciones").performClick()
            preference.assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, updated))
        } finally {
            preference.performClick()
        }
    }

    @Test
    fun homeFiltersProductsAndOpensTheSelectedProduct() {
        enterMarketplace()

        compose.onNodeWithText("Textiles").performScrollTo().performClick()
        compose.onNodeWithText("Tejido de Alpaca").assertIsDisplayed()
        compose.onNodeWithText("Tejido de Oveja").assertIsDisplayed()
        compose.onNodeWithText("Cerámica de Chulucanas").assertDoesNotExist()

        compose.onNodeWithText("Cerámica").performScrollTo().performClick()
        compose.onNodeWithText("Cerámica de Chulucanas").assertIsDisplayed()
        compose.onNodeWithText("Tejido de Alpaca").assertDoesNotExist()

        compose.onNodeWithText("Alimentos").performScrollTo().performClick()
        compose.onNodeWithText("Café peruano en grano").assertIsDisplayed()
        compose.onNodeWithText("Cerámica de Chulucanas").assertDoesNotExist()

        compose.onNodeWithText("Todos").performScrollTo().performClick()
        compose.onNodeWithText("Tejido de Alpaca").assertExists()
        compose.onNodeWithText("Café peruano en grano").assertExists()
        compose.onNodeWithText("Cerámica de Chulucanas").performScrollTo().performClick()
        compose.onNodeWithText("Cerámica de Chulucanas").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Cotizar").assertExists()

        pressBack()
        compose.onNodeWithText("Productos destacados").assertIsDisplayed()
    }

    @Test
    fun catalogOpensProductDetailAndQuotation() {
        enterMarketplace()
        compose.onNodeWithContentDescription("Catálogo").performClick()
        compose.onAllNodesWithText("Tejido de Alpaca")[0].performClick()
        compose.onNodeWithText("Disponible: 20 unidades").performScrollTo().assertIsDisplayed()

        compose.onNodeWithText("Cotizar").performClick() // barra fija: no está dentro del scroll
        compose.onNodeWithText("Solicitar cotización").assertIsDisplayed()
        compose.onNodeWithText("Guardar solicitud").performScrollTo().performClick()
        waitForText("Solicitud guardada")
        compose.onNodeWithText("Ver mis cotizaciones").performClick()
        waitForText("Tejido de Alpaca")
        compose.onNodeWithText("1 unidad").assertIsDisplayed()
    }

    @Test
    fun profileOpensAccount() {
        enterMarketplace()
        compose.onNodeWithContentDescription("Perfil").performClick()
        compose.onNodeWithText("Mi cuenta").performClick()
        compose.onNodeWithText("Datos personales").assertIsDisplayed()
    }

    @Test
    fun settingsOpensSyncAndAbout() {
        enterMarketplace()
        openSettings()
        compose.onNodeWithText("Datos en el dispositivo").performClick()
        compose.onNodeWithText("Productos del catálogo").assertIsDisplayed()

        openSettings()
        compose.onNodeWithText("Acerca de Tinkuy").performClick()
        compose.onNodeWithText("Modo sin conexión").assertIsDisplayed()
    }

    @Test
    fun registrationOpensPasswordAndVerification() {
        renderApp(signedIn = false)
        completeRegistration()
        waitForText("Verifica tu correo")
        waitForText("Ya verifiqué mi correo")
        compose.onNodeWithText("Ya verifiqué mi correo").performClick()
        compose.onNodeWithText("Aún no verificaste tu correo.", substring = true).assertExists()
        runBlocking {
            val registered = checkNotNull(database.buyerDao().findProfile(BUYER.uid))
            assertEquals("987654321", registered.phone)
            assertEquals("Pérez", registered.surnames)
        }
    }

    @Test
    fun registrationDoesNotWriteProfileAfterTheSessionSwitchesToAnotherUid() {
        renderApp(signedIn = false, switchAfterRegistration = true)
        completeRegistration()
        waitForText("Productos destacados")
        runBlocking {
            assertEquals(null, database.buyerDao().findProfile(OTHER_UID))
        }
    }

    private fun completeRegistration() {
        compose.onNodeWithText("Crear Cuenta").performClick()
        enterText("Nombres", "María")
        enterText("Apellidos", "Pérez")
        enterText("Correo electrónico", "maria@example.test")
        enterText("Teléfono", "987654321")
        closeSoftKeyboard()
        compose.onNodeWithText("Siguiente").performClick()
        compose.onNodeWithText("Crea tu contraseña").assertIsDisplayed()
        enterText("Contraseña", "Tinkuy123!")
        enterText("Repetir contraseña", "Tinkuy123!")
        closeSoftKeyboard()
        compose.onNodeWithText("Crear cuenta").performClick()
    }

    @Test
    fun unverifiedRestoredSessionOpensVerification() {
        renderApp(signedIn = true, verified = false)
        waitForText("Verifica tu correo")
        compose.onNodeWithText("Productos destacados").assertDoesNotExist()
    }

    private fun enterMarketplace() {
        renderApp(signedIn = true)
        waitForText("Tejido de Alpaca")
        compose.onNodeWithText("Productos destacados").assertIsDisplayed()
    }

    private fun renderApp(signedIn: Boolean, verified: Boolean = true, switchAfterRegistration: Boolean = false) {
        val repositories = MarketplaceRepositories(database)
        val auth = AuthViewModel(TestAuthRepository(signedIn, verified, switchAfterRegistration), repositories.buyer)
        compose.setContent {
            MyApplicationTinkuyTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize().safeDrawingPadding()) {
                    TinkuyApp(repositories, auth)
                }
            }
        }
    }

    private fun waitForText(text: String) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun enterText(label: String, value: String) {
        compose.onNode(hasText(label) and hasSetTextAction()).performTextInput(value)
    }

    /** El código visible del pedido es id.take(8).uppercase(); el resto del UUID de prueba es relleno. */
    private suspend fun seedOrder(code: String, status: OrderStatus, product: Product) {
        val id = code.lowercase() + "-0000-4000-8000-000000000000"
        database.orderDao().insertOrder(
            OrderEntity(
                id, BUYER.uid, "producer-test", "CART", "test-$code",
                LocalDate.of(2026, 11, 30).toEpochDay(), status.name, 0L, "PENDING_CREATE"
            )
        )
        database.orderDao().insertItems(listOf(OrderItemEntity(id, 0, product.name, 1, product.title, product.unitPrice * 100L)))
    }

    private fun openSettings() {
        compose.onNodeWithContentDescription("Perfil").performClick()
        compose.onNodeWithText("Configuración").performScrollTo().performClick()
    }

    private class TestAuthRepository(
        signedIn: Boolean,
        verified: Boolean,
        private val switchAfterRegistration: Boolean
    ) : AuthRepository {
        override val session = kotlinx.coroutines.flow.MutableStateFlow(BUYER.copy(emailVerified = verified).takeIf { signedIn })
        override val currentUser: AuthUser? get() = session.value

        override suspend fun login(email: String, password: String): Result<Unit> {
            session.value = BUYER.copy(email = email)
            return Result.success(Unit)
        }

        override suspend fun register(name: String, surname: String, email: String, password: String): Result<String> {
            session.value = if (switchAfterRegistration) {
                AuthUser(OTHER_UID, "Otra cuenta", "other@example.test", true)
            } else {
                BUYER.copy(name = "$name $surname", email = email, emailVerified = false)
            }
            return Result.success(BUYER.uid)
        }

        override suspend fun sendPasswordReset(email: String) = Result.success(Unit)

        override suspend fun sendEmailVerification() = Result.success(Unit)

        override suspend fun isEmailVerified() = currentUser?.emailVerified == true

        override fun logout() {
            session.value = null
        }
    }

    private companion object {
        const val OTHER_UID = "smoke-other-account"
        val BUYER = AuthUser("smoke-buyer", "María Pérez", "maria@example.test", true)
    }
}
