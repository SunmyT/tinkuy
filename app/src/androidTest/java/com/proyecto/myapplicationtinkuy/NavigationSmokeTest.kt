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
import androidx.compose.ui.test.performTextReplacement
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
        compose.onNodeWithContentDescription("Perfil").performClick()
        compose.onNodeWithText("Notificaciones").performScrollTo().performClick()
        val preference = compose.onNodeWithText("Cambios en mis pedidos")
        val initial = preference.fetchSemanticsNode().config[SemanticsProperties.ToggleableState]
        val updated = if (initial == ToggleableState.On) ToggleableState.Off else ToggleableState.On
        preference.performClick()
        try {
            compose.onNodeWithContentDescription("Volver").performClick()
            compose.onNodeWithText("Notificaciones").performScrollTo().performClick()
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
        pressBack()
        compose.onNodeWithText("Productos destacados").assertIsDisplayed()
    }

    @Test
    fun catalogOpensProductDetailAndQuotation() {
        runBlocking {
            val repositories = MarketplaceRepositories(database)
            repositories.products.seedIfEmpty()
            val alpaca = checkNotNull(database.productDao().getById(Product.Alpaca.name))
            database.productDao().upsert(alpaca.copy(ownerId = "producer-test"))
        }
        enterMarketplace()
        compose.onNodeWithContentDescription("Catálogo").performClick()
        compose.onAllNodesWithText("Tejido de Alpaca")[0].performClick()
        compose.onNodeWithText("Disponible: 20").performScrollTo().assertIsDisplayed()

        compose.onNodeWithText("Cotizar").performClick() // barra fija: no está dentro del scroll
        compose.onNodeWithText("Solicitar cotización").assertIsDisplayed()
        compose.onNodeWithText("Guardar solicitud").performScrollTo().performClick()
        waitForText("Solicitud guardada")
        compose.onNodeWithText("Cotización").assertIsDisplayed()
        compose.onNodeWithText("Volver al inicio").assertExists()
        compose.onNodeWithText("Ver mis cotizaciones").performClick()
        waitForText("Tejido de Alpaca")
        compose.onNodeWithText("1 unidad").assertIsDisplayed()
        pressBack()
        compose.onNodeWithText("Solicitud guardada").assertDoesNotExist()
        compose.onNodeWithText("Solicitar cotización").assertDoesNotExist()
        compose.onNodeWithText("Cotizar").assertExists()
    }

    @Test
    fun producerCanOpenIncompleteProductWithoutCrashing() {
        val uid = "product-ui-${java.util.UUID.randomUUID()}"
        val authentication = TestAuthRepository(true, true, false)
        authentication.session.value = AuthUser(uid, "Productora", "product-ui@example.test", true)
        runBlocking {
            database.productDao().upsert(com.proyecto.myapplicationtinkuy.data.local.entity.ProductEntity(
                "incomplete", uid, null, "Producto sin foto", "", 0, 0, "", "", true, "", ""
            ))
        }
        renderApp(signedIn = true, authentication = authentication)
        compose.onNodeWithContentDescription("Perfil").performClick()
        compose.onNodeWithText("Activar modo productor").performScrollTo().performClick()
        compose.onNodeWithText("Confirmar").performClick()
        compose.onNodeWithText("Mis productos").performScrollTo().performClick()
        waitForText("Producto sin foto")
        compose.onNodeWithText("Sin categoría").assertIsDisplayed()
        compose.onNodeWithText("Precio sin indicar").assertIsDisplayed()
        compose.onNodeWithContentDescription("Sin foto del producto").assertIsDisplayed()
        compose.onNodeWithText("Editar").assertExists()
        compose.onNodeWithContentDescription("Volver").performClick()
        compose.onNodeWithText("Volver al modo comprador").performScrollTo().performClick()
        compose.onNodeWithText("Confirmar").performClick()
        compose.onNodeWithText("Mis productos").assertDoesNotExist()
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

    @Test
    fun favoritesReturnToTheirActualOrigin() {
        enterMarketplace()
        compose.onNodeWithContentDescription("Favoritos").performClick()
        compose.onNodeWithContentDescription("Volver").performClick()
        compose.onNodeWithText("Productos destacados").assertIsDisplayed()
        compose.onNodeWithContentDescription("Perfil").performClick()
        compose.onNodeWithText("Favoritos").performScrollTo().performClick()
        pressBack()
        compose.onNodeWithText("Mi cuenta").assertIsDisplayed()
    }

    @Test
    fun orderFromInboxReturnsToTheInbox() {
        val code = "A0156154"
        runBlocking {
            seedOrder(code, OrderStatus.CONFIRMED, Product.Sheep)
            database.orderDao().insertEvent(com.proyecto.myapplicationtinkuy.data.local.entity.OrderEventEntity(
                "confirmed-event", code.lowercase() + "-0000-4000-8000-000000000000",
                "PENDING", "CONFIRMED", "producer-test", 1L
            ))
        }
        enterMarketplace()
        compose.onNodeWithContentDescription("Notificaciones").performClick()
        waitForText("Pedido · Confirmado")
        compose.onNodeWithText("Ver detalle").performClick()
        compose.onNodeWithText("Seguimiento").assertIsDisplayed()
        pressBack()
        compose.onNodeWithText("Pedido · Confirmado").assertIsDisplayed()
    }

    @Test
    fun loginPasswordVisibilityCanBeToggled() {
        renderApp(signedIn = false)
        compose.onNodeWithText("Iniciar Sesión", ignoreCase = true).performClick()
        compose.onNodeWithContentDescription("Mostrar contraseña").performClick()
        compose.onNodeWithContentDescription("Ocultar contraseña").performClick()
        compose.onNodeWithContentDescription("Mostrar contraseña").assertExists()
    }

    @Test
    fun homeAndInboxUseOnlyTheCurrentAccount() {
        val uid = "notification-producer-${java.util.UUID.randomUUID()}"
        runBlocking {
            val buyer = MarketplaceRepositories(database).buyer
            buyer.saveProfile(uid, com.proyecto.myapplicationtinkuy.model.buyer.BuyerProfile("María"))
            buyer.saveProfile(OTHER_UID, com.proyecto.myapplicationtinkuy.model.buyer.BuyerProfile("Alejandra"))
            database.quoteDao().insert(com.proyecto.myapplicationtinkuy.data.local.entity.QuoteEntity(
                "sender", "private-request", "product-id", "Producto", "María", 1, "Consulta privada",
                1L, producerId = uid, syncStatus = "SYNCED"
            ))
        }
        val authentication = TestAuthRepository(true, true, false)
        renderApp(signedIn = true, authentication = authentication)
        compose.runOnIdle { authentication.session.value = BUYER.copy(uid = uid) }
        waitForText("María.")
        compose.onNodeWithContentDescription("Perfil").performClick()
        compose.onNodeWithText("Activar modo productor").performScrollTo().performClick()
        compose.onNodeWithText("Confirmar").performClick()
        compose.onNodeWithContentDescription("Inicio").performClick()
        compose.onNodeWithContentDescription("Notificaciones").performClick()
        waitForText("Nueva solicitud recibida")
        compose.onNodeWithText("Ver detalle").performClick()
        waitForText("Detalle de solicitud")
        compose.onNodeWithText("Consulta privada").assertIsDisplayed()
        compose.onNodeWithContentDescription("Volver").performClick()
        waitForText("Nueva solicitud recibida")
        compose.runOnIdle {
            authentication.session.value = AuthUser(OTHER_UID, null, "other@example.test", true)
        }
        waitForText("Alejandra.")
        compose.onNodeWithText("María.").assertDoesNotExist()
        compose.onNodeWithContentDescription("Notificaciones").performClick()
        waitForText("Aún no tienes notificaciones.")
        compose.onNodeWithText("Nueva solicitud recibida").assertDoesNotExist()
        compose.runOnIdle { authentication.session.value = BUYER.copy(uid = uid) }
        waitForText("María.")
        compose.onNodeWithContentDescription("Notificaciones").performClick()
        waitForText("Nueva solicitud recibida")
    }

    @Test
    fun producerFormPrefillsPriceAndRecalculatesTotal() {
        val uid = "quote-form-${java.util.UUID.randomUUID()}"
        val auth = TestAuthRepository(true, true, false)
        auth.session.value = BUYER.copy(uid = uid)
        runBlocking {
            MarketplaceRepositories(database).products.seedIfEmpty()
            val product = checkNotNull(database.productDao().getById(Product.Alpaca.name))
            database.productDao().upsert(product.copy(ownerId = uid, priceCents = 4500))
            database.quoteDao().insert(com.proyecto.myapplicationtinkuy.data.local.entity.QuoteEntity(
                "buyer", "quote-test", product.id, product.name, "Productor", 3, "A medida",
                1L, producerId = uid, syncStatus = "SYNCED"
            ))
        }
        renderApp(signedIn = true, authentication = auth)
        compose.onNodeWithContentDescription("Perfil").performClick()
        compose.onNodeWithText("Activar modo productor").performScrollTo().performClick()
        compose.onNodeWithText("Confirmar").performClick()
        compose.onNodeWithText("Solicitudes recibidas").performScrollTo().performClick()
        waitForText("Enviar propuesta")
        compose.onNodeWithText("Enviar propuesta").performScrollTo().performClick()
        compose.onNodeWithText("Preparar propuesta").assertIsDisplayed()
        compose.onNodeWithText("Total: S/ 135.00").assertExists()
        compose.onNode(hasText("Precio unitario en soles") and hasSetTextAction()).performTextReplacement("40")
        compose.onNodeWithText("Total: S/ 120.00").assertExists()
        compose.onNodeWithText("Descuento:", substring = true).assertExists()
    }

    @Test
    fun editedProfilePersistsAndUpdatesHomeGreeting() {
        runBlocking {
            MarketplaceRepositories(database).buyer.saveProfile(BUYER.uid,
                com.proyecto.myapplicationtinkuy.model.buyer.BuyerProfile("Nombre anterior"))
        }
        enterMarketplace()
        compose.onNodeWithContentDescription("Perfil").performClick()
        compose.onNodeWithText("Mi cuenta").performClick()
        compose.onNodeWithText("Editar").performClick()
        compose.onNode(hasText("Nombre completo") and hasSetTextAction()).performScrollTo()
            .performTextReplacement("Rosa Quispe")
        closeSoftKeyboard()
        compose.onNodeWithText("Guardar cambios").performScrollTo().performClick()
        waitForText("Tus cambios se guardaron en este dispositivo.")
        compose.onNodeWithContentDescription("Inicio").performClick()
        waitForText("Rosa Quispe.")
        assertEquals("Rosa Quispe", runBlocking { database.buyerDao().findProfile(BUYER.uid)?.name })
    }

    @Test
    fun proposalNotificationOpensTheRecordWithItsDetails() {
        runBlocking {
            database.proposalDao().insert(com.proyecto.myapplicationtinkuy.data.local.entity.ProposalEntity(
                "proposal-test", "request-test", BUYER.uid, "producer-test", 4500, 13500, 3,
                "2099-12-01", "PENDING", 1L, 1L, "SYNCED", details = "Lana natural"
            ))
        }
        enterMarketplace()
        compose.onNodeWithContentDescription("Notificaciones").performClick()
        waitForText("Nueva propuesta recibida")
        compose.onNodeWithText("Ver detalle").performClick()
        waitForText("Detalle de propuesta recibida")
        compose.onNodeWithText("Lana natural").assertIsDisplayed()
        pressBack()
        waitForText("Nueva propuesta recibida")
    }

    @Test
    fun reopeningOrdersShowsConfirmedOrdersEvenAfterFilteringPending() {
        runBlocking { seedOrder("A0156154", OrderStatus.CONFIRMED, Product.Sheep) }
        enterMarketplace()
        compose.onNodeWithContentDescription("Perfil").performClick()
        compose.onNodeWithText("Mis pedidos").performScrollTo().performClick()
        waitForText("Pedido #A0156154")
        compose.onNodeWithText("Pendientes").performClick()
        compose.onNodeWithText("Pedido #A0156154").assertDoesNotExist()
        compose.onNodeWithText("Ver todos los pedidos").assertExists()
        pressBack()
        compose.onNodeWithText("Mis pedidos").performScrollTo().performClick()
        waitForText("Pedido #A0156154")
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

    private fun renderApp(
        signedIn: Boolean,
        verified: Boolean = true,
        switchAfterRegistration: Boolean = false,
        authentication: TestAuthRepository = TestAuthRepository(signedIn, verified, switchAfterRegistration)
    ) {
        val repositories = MarketplaceRepositories(database)
        val auth = AuthViewModel(authentication, repositories.buyer)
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
                LocalDate.of(2026, 11, 30).toEpochDay(), status.name, 0L, "SYNCED"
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
