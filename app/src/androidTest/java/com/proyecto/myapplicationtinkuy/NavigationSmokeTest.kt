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
    // Prepara una base de prueba con los datos que necesita la pantalla.
    fun openDatabase() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        runBlocking {
            database.categoryDao().upsertAll(fixtureCategories())
            database.productDao().upsertAll(fixtureProducts())
        }
    }

    @After
    // Cierra la base de prueba y libera sus recursos.
    fun closeDatabase() {
        database.close()
    }

    @Test
    // Comprueba que la búsqueda encuentre productos por nombre en todo el catálogo.
    fun searchMatchesNamesAcrossTheCatalog() {
        enterMarketplace()
        compose.onNodeWithContentDescription("Buscar productos").performTextInput("ceramica chulucanas")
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
    // Comprueba los filtros de estado y la apertura del pedido seleccionado.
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
    // Comprueba que una preferencia de notificaciones permanezca al salir y volver a la pantalla.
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
    // Comprueba que Inicio filtre los productos y abra el detalle del seleccionado.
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
    // Comprueba que el catálogo permita abrir el producto y su solicitud de cotización.
    fun catalogOpensProductDetailAndQuotation() {
        runBlocking {
            val alpaca = Product.Alpaca.toEntity()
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
    // Comprueba que el productor pueda abrir un producto incompleto sin cerrar la aplicación.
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
    // Comprueba que el acceso desde Perfil abra los datos de la cuenta.
    fun profileOpensAccount() {
        enterMarketplace()
        compose.onNodeWithContentDescription("Perfil").performClick()
        compose.onNodeWithText("Mi cuenta").performClick()
        compose.onNodeWithText("Datos personales").assertIsDisplayed()
    }

    @Test
    // Comprueba que Configuración permita abrir Sincronización y Acerca de.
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
    // Comprueba que el registro avance al formulario de contraseña y a la verificación del correo.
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
    // Comprueba que un registro no escriba un perfil si se inicia otra sesión antes de terminar.
    fun registrationDoesNotWriteProfileAfterTheSessionSwitchesToAnotherUid() {
        renderApp(signedIn = false, switchAfterRegistration = true)
        completeRegistration()
        waitForText("Productos destacados")
        runBlocking {
            assertEquals(null, database.buyerDao().findProfile(OTHER_UID))
        }
    }

    @Test
    // Comprueba que al volver desde un favorito se respete la pantalla de origen.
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
    // Comprueba que el seguimiento abierto desde una notificación regrese a la bandeja.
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
    // Comprueba que se pueda mostrar y ocultar la contraseña en el inicio de sesión.
    fun loginPasswordVisibilityCanBeToggled() {
        renderApp(signedIn = false)
        compose.onNodeWithText("Iniciar Sesión", ignoreCase = true).performClick()
        compose.onNodeWithContentDescription("Mostrar contraseña").performClick()
        compose.onNodeWithContentDescription("Ocultar contraseña").performClick()
        compose.onNodeWithContentDescription("Mostrar contraseña").assertExists()
    }

    @Test
    // Comprueba que el saludo y las notificaciones cambien al iniciar sesión con otra cuenta.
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
        waitForText(", María!", substring = true)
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
        waitForText(", Alejandra!", substring = true)
        compose.onNodeWithText(", María!", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Notificaciones").performClick()
        waitForText("Aún no tienes notificaciones.")
        compose.onNodeWithText("Nueva solicitud recibida").assertDoesNotExist()
        compose.runOnIdle { authentication.session.value = BUYER.copy(uid = uid) }
        waitForText(", María!", substring = true)
        compose.onNodeWithContentDescription("Notificaciones").performClick()
        waitForText("Nueva solicitud recibida")
    }

    @Test
    // Comprueba que el formulario tome el precio del catálogo y recalcule el total y el ahorro.
    fun producerFormPrefillsPriceAndRecalculatesTotal() {
        val uid = "quote-form-${java.util.UUID.randomUUID()}"
        val auth = TestAuthRepository(true, true, false)
        auth.session.value = BUYER.copy(uid = uid)
        runBlocking {
            val product = Product.Alpaca.toEntity()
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
        compose.onNodeWithText("Ahorro: S/ 15.00").assertExists()
    }

    @Test
    // Comprueba que editar el nombre lo guarde y actualice el saludo de Inicio.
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
        waitForText(", Rosa Quispe!", substring = true)
        assertEquals("Rosa Quispe", runBlocking { database.buyerDao().findProfile(BUYER.uid)?.name })
    }

    @Test
    // Comprueba que una notificación de propuesta abra el registro con sus condiciones.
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
    // Comprueba que al volver a pedidos aparezcan los confirmados aunque antes se filtraran los pendientes.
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

    // Completa el flujo de registro simulado para comprobar qué pantalla se abre después.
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
    // Comprueba que una sesión recuperada sin correo verificado abra la verificación.
    fun unverifiedRestoredSessionOpensVerification() {
        renderApp(signedIn = true, verified = false)
        waitForText("Verifica tu correo")
        compose.onNodeWithText("Productos destacados").assertDoesNotExist()
    }

    // Abre Tinkuy con la sesión simulada que necesita el escenario de prueba.
    private fun enterMarketplace() {
        renderApp(signedIn = true)
        waitForText("Tejido de Alpaca")
        compose.onNodeWithText("Productos destacados").assertIsDisplayed()
    }

    // Abre Tinkuy con la sesión simulada que necesita el escenario de prueba.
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

    // Espera a que aparezca el texto solicitado en la interfaz de prueba.
    private fun waitForText(text: String, substring: Boolean = false) {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
        }
    }

    // Escribe un valor en el campo identificado por su etiqueta.
    private fun enterText(label: String, value: String) {
        compose.onNode(hasText(label) and hasSetTextAction()).performTextInput(value)
    }

    // Guarda un pedido de prueba con el estado solicitado para probar su presentación.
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

    // Abre la configuración como parte del escenario de navegación.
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

        // Simula un inicio de sesión para comprobar la navegación sin usar una cuenta real.
        override suspend fun login(email: String, password: String): Result<Unit> {
            session.value = BUYER.copy(email = email)
            return Result.success(Unit)
        }

        // Simula el registro y permite probar qué ocurre si la sesión cambia antes de guardar el perfil.
        override suspend fun register(name: String, surname: String, email: String, password: String): Result<String> {
            session.value = if (switchAfterRegistration) {
                AuthUser(OTHER_UID, "Otra cuenta", "other@example.test", true)
            } else {
                BUYER.copy(name = "$name $surname", email = email, emailVerified = false)
            }
            return Result.success(BUYER.uid)
        }

        // Simula el envío del correo de recuperación en la prueba de navegación.
        override suspend fun sendPasswordReset(email: String) = Result.success(Unit)

        // Simula el envío del correo de verificación en la prueba de registro.
        override suspend fun sendEmailVerification() = Result.success(Unit)

        // Devuelve si la sesión simulada tiene el correo verificado.
        override suspend fun isEmailVerified() = currentUser?.emailVerified == true

        // Simula el cierre de la sesión durante la prueba de navegación.
        override fun logout() {
            session.value = null
        }
    }

    private companion object {
        const val OTHER_UID = "smoke-other-account"
        val BUYER = AuthUser("smoke-buyer", "María Pérez", "maria@example.test", true)
    }
}
