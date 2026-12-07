package com.proyecto.myapplicationtinkuy

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.proyecto.myapplicationtinkuy.data.MarketplaceRepositories
import com.proyecto.myapplicationtinkuy.model.buyer.BuyerProfile
import com.proyecto.myapplicationtinkuy.ui.auth.AuthViewModel
import com.proyecto.myapplicationtinkuy.ui.auth.AuthUiState
import com.proyecto.myapplicationtinkuy.ui.profile.ProfileViewModel
import com.proyecto.myapplicationtinkuy.ui.components.Header
import com.proyecto.myapplicationtinkuy.ui.components.Page
import com.proyecto.myapplicationtinkuy.ui.order.OrdersScreen
import com.proyecto.myapplicationtinkuy.ui.order.TrackingScreen
import com.proyecto.myapplicationtinkuy.model.catalog.visibleFavorites
import com.proyecto.myapplicationtinkuy.ui.products.ProductUiState
import com.proyecto.myapplicationtinkuy.ui.products.ProductViewModel
import com.proyecto.myapplicationtinkuy.ui.screens.AccountScreen
import com.proyecto.myapplicationtinkuy.ui.screens.CatalogScreen
import com.proyecto.myapplicationtinkuy.ui.screens.DetailScreen
import com.proyecto.myapplicationtinkuy.ui.screens.FavoritesScreen
import com.proyecto.myapplicationtinkuy.ui.screens.HomeScreen
import com.proyecto.myapplicationtinkuy.ui.screens.NotificationsScreen
import com.proyecto.myapplicationtinkuy.ui.screens.ProducerScreen
import com.proyecto.myapplicationtinkuy.ui.screens.login.ForgotPasswordScreen
import com.proyecto.myapplicationtinkuy.ui.screens.login.LoginScreen
import com.proyecto.myapplicationtinkuy.ui.screens.login.PasswordScreen
import com.proyecto.myapplicationtinkuy.ui.screens.login.RegisterScreen
import com.proyecto.myapplicationtinkuy.ui.screens.login.VerifyScreen
import com.proyecto.myapplicationtinkuy.ui.screens.quote.QuoteRequestsScreen
import com.proyecto.myapplicationtinkuy.ui.screens.quote.QuoteSavedScreen
import com.proyecto.myapplicationtinkuy.ui.screens.quote.QuoteScreen
import com.proyecto.myapplicationtinkuy.ui.screens.welcome.WelcomeScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import com.proyecto.myapplicationtinkuy.ui.quote.ProposalsRoute
import com.proyecto.myapplicationtinkuy.ui.cart.CartViewModel
import com.proyecto.myapplicationtinkuy.ui.quote.QuoteViewModel

internal val Accent = Color(0xFF17594D)
internal val AccentSoft = Color(0xFFE4F0EA)
internal val Green = Color(0xFF4CAF50)
internal val Blue = Color(0xFF1781F7)

internal enum class Screen {
    Welcome, Login, Register, Password, Verify, Forgot,
    Home, Catalog, Detail, Producer, Cart, OrderDone, Quote, QuoteDone,
    Orders, Tracking, Profile, Account, History, Notifications, Settings,
    Help, Sync, Favorites, About, Requests, Proposals
}

@Composable
internal fun TinkuyApp(repositories: MarketplaceRepositories, authVm: AuthViewModel = viewModel()) {
    val authState by authVm.state.collectAsStateWithLifecycle()
    val currentUser by authVm.session.collectAsStateWithLifecycle()
    val profileFactory = remember(repositories) {
        viewModelFactory { initializer { ProfileViewModel(repositories.buyer) } }
    }
    val profileVm: ProfileViewModel = viewModel(factory = profileFactory)
    val ownerId = currentUser?.takeIf { it.emailVerified }?.uid
    val initialScreen = when {
        ownerId != null -> Screen.Home
        currentUser != null -> Screen.Verify
        else -> Screen.Welcome
    }
    key(currentUser?.uid, initialScreen) {
        SessionScreens(
            repositories, authVm, profileVm, authState, ownerId,
            currentUser?.email.orEmpty(), initialScreen
        )
    }
}

@Composable
private fun SessionScreens(
    repositories: MarketplaceRepositories,
    authVm: AuthViewModel,
    profileVm: ProfileViewModel,
    authState: AuthUiState,
    ownerId: String?,
    email: String,
    initialScreen: Screen
) {
    val productFactory = remember(repositories) {
        viewModelFactory { initializer { ProductViewModel(repositories.products) } }
    }
    val productVm: ProductViewModel = viewModel(factory = productFactory)
    val catalogState by productVm.uiState.collectAsStateWithLifecycle()
    val catalogProducts = (catalogState as? ProductUiState.Content)?.products.orEmpty()
    val history = localRead(ownerId, repositories.orders::observeByOwner, "los pedidos")
    val cartFactory = remember(ownerId, repositories) {
        viewModelFactory { initializer { CartViewModel(ownerId, repositories.cart) } }
    }
    val quoteFactory = remember(ownerId, repositories) {
        viewModelFactory { initializer { QuoteViewModel(ownerId, repositories.quotes) } }
    }
    val cartVm: CartViewModel = viewModel(key = "cart-$ownerId", factory = cartFactory)
    val quoteVm: QuoteViewModel = viewModel(key = "quote-$ownerId", factory = quoteFactory)
    val cart by cartVm.state.collectAsStateWithLifecycle()
    val quoteWrite by quoteVm.state.collectAsStateWithLifecycle()
    val quotes = localRead(ownerId, repositories.quotes::observeByOwner, "las cotizaciones")
    val profile = localRead(ownerId, profileVm::observeProfile, "el perfil")
    val write by profileVm.write.collectAsStateWithLifecycle()
    val profileWrite = write.takeIf { it.uid == ownerId }
    val favorites = localRead(ownerId, repositories.buyer::observeFavoriteIds, "los favoritos")
    val dismissed = localRead(ownerId, repositories.buyer::observeDismissedProposalIds, "las propuestas")
    val controller = rememberTinkuyController(ownerId, repositories, initialScreen)
    DisposableEffect(controller) {
        onDispose {
            controller.clearSession()
            profileVm.clear()
        }
    }
    val screen = controller.screen
    val go: (Screen) -> Unit = controller::navigate
    val back: () -> Unit = controller::back
    val openProduct: (Product) -> Unit = controller::openProduct
    val product = controller.product
    val orders = controller.orders(history.value.orEmpty())
    val buyer = profile.value ?: BuyerProfile("", email = email)
    val favoriteIds = favorites.value.orEmpty()
    val visibleFavorites = catalogProducts.visibleFavorites(favoriteIds)
    val isFavorite = product.name in favoriteIds
    val savingCart = cart.saving
    LaunchedEffect(screen) { if (screen != Screen.Verify) authVm.clearMessages() }
    BackHandler(enabled = controller.history.size > 1, onBack = back)
    when (screen) {
        Screen.Welcome -> WelcomeScreen(
            onLoginClick = { go(Screen.Login) },
            onCreateAccountClick = { go(Screen.Register) }
        )
        Screen.Login -> LoginScreen( // CAMBIO
            state = authState,
            onLogin = authVm::login,
            onForgotPassword = { go(Screen.Forgot) },
            onRegister = { go(Screen.Register) }
        )
        Screen.Register -> RegisterScreen( // CAMBIO
            onBack = { go(Screen.Login) },
            onNext = { n, s, e, p ->
                authVm.saveRegistration(n, s, e, p)
                go(Screen.Password)
            }
        )
        Screen.Password -> PasswordScreen( // CAMBIO
            state = authState,
            onBack = { go(Screen.Register) },
            onCreateAccount = authVm::register
        )
        Screen.Verify -> VerifyScreen( // CAMBIO
            state = authState,
            email = email,
            onBack = authVm::logout,
            onVerify = authVm::checkVerified,
            onResend = authVm::resendVerification
        )
        Screen.Forgot -> ForgotPasswordScreen( // CAMBIO
            state = authState,
            onBack = { go(Screen.Login) },
            onSendInstructions = { email -> authVm.resetPassword(email) },
            onBackToLogin = { go(Screen.Login) }
        )
        Screen.Home -> HomeScreen(
            go, controller.homeCategory, { controller.homeCategory = it }, controller.homeQuery, { controller.homeQuery = it },
            openProduct, catalogState, productVm::retry
        )
        Screen.Catalog -> CatalogScreen(
            go, controller.catalogCategory, { controller.catalogCategory = it }, controller.catalogQuery, { controller.catalogQuery = it },
            openProduct, catalogState, productVm::retry
        )
        Screen.Detail -> DetailScreen(
            product = product,
            go = go,
            back = back,
            isFavorite = isFavorite,
            canToggleFavorite = favorites.message == null && !controller.busy(MarketplaceWrite.Favorite),
            onToggleFavorite = { controller.setFavorite(product, !isFavorite) },
            cartBusy = savingCart,
            actionError = cart.error ?: controller.error(MarketplaceWrite.Favorite),
            add = { cartVm.change(product, 1) { if (controller.screen == Screen.Detail) go(Screen.Cart) } }
        )
        Screen.Producer -> ProducerScreen(product, go, openProduct)
        Screen.Cart -> {
            val snapshot = cart.snapshot
            when {
                snapshot == null -> Page(Screen.Cart, go) {
                    Column {
                        Header("Carrito", back = back)
                        Text(cart.error ?: "Inicia sesión para ver tu carrito.", Modifier.padding(20.dp))
                    }
                }
                snapshot.items.isEmpty() -> EmptyCart(go)
                else -> Cart(
                    go, snapshot.items, { item, delta -> cartVm.change(item, delta) }, savingCart,
                    cart.error,
                    onConfirm = {
                        cartVm.checkout(snapshot.checkoutId) { order ->
                            controller.cartOrderSaved(order)
                        }
                    }
                )
            }
        }
        Screen.OrderDone -> OrderDone(go)
        Screen.Quote -> QuoteScreen(
            product, go, quoteWrite.saving, quoteWrite.error,
            { id, quantity, details ->
                quoteVm.save(id, product, quantity, details) {
                    if (controller.screen == Screen.Quote && controller.product == product) go(Screen.QuoteDone)
                }
            }
        )
        Screen.QuoteDone -> QuoteSavedScreen(go)
        Screen.Orders -> OrdersScreen(
            orders,
            controller.orderFilter,
            { controller.orderFilter = it },
            controller::openOrder,
            go,
            back,
            history.message
        )

        Screen.Tracking -> {
            val selectedOrder = controller.selectedOrder(orders)
            if (selectedOrder != null) {
                TrackingScreen(selectedOrder, go, back)
            } else {
                Page(Screen.Tracking, go) {
                    Column {
                        Header("Seguimiento", back = back)
                        Text(history.message ?: "Pedido no disponible.", Modifier.padding(20.dp))
                    }
                }
            }
        }
        Screen.Profile -> Profile(
            go,
            name = buyer.name.ifBlank { "Usuario" },
            email = email,
            onLogout = {
                controller.clearSession()
                authVm.logout()
                go(Screen.Welcome)
            }
        )
        Screen.Account -> key(ownerId) {
            AccountScreen(
                go, buyer, email, profileWrite?.saving == true,
                profileWrite?.error, { if (ownerId != null) profileVm.save(ownerId, it) }, profile.message
            )
        }
        Screen.History -> History(go)
        Screen.Notifications -> NotificationsScreen(go, back)
        Screen.Settings -> Settings(go)
        Screen.Help -> Help(go)
        Screen.Sync -> Sync(
            go,
            catalogProducts.size,
            cart.snapshot?.items?.sumOf { it.quantity },
            history.value?.size,
            quotes.value?.size,
            if (favorites.value == null || catalogState !is ProductUiState.Content) null else visibleFavorites.size
        )
        Screen.Favorites -> FavoritesScreen(
            go, visibleFavorites.mapNotNull { it.toProduct() },
            openProduct, favorites.message
        )
        Screen.About -> About(go)
        Screen.Requests -> QuoteRequestsScreen(go, quotes.value.orEmpty(), quotes.message, back)
        Screen.Proposals -> ProposalsRoute(ownerId, repositories, orders, go, controller::openOrder, dismissed.value.orEmpty())
    }
}

@Composable
private fun <T> localRead(ownerId: String?, observe: (String) -> Flow<T>, label: String): LocalRead<T> =
    key(ownerId) {
        val source = remember(ownerId, observe) {
            if (ownerId == null) flowOf(LocalRead<T>())
            else observe(ownerId)
                .map { LocalRead(value = it) }
                .catch { emit(LocalRead(message = "No pudimos cargar $label.")) }
        }
        val initial: LocalRead<T> =
            if (ownerId == null) LocalRead() else LocalRead(message = "Cargando $label…")
        source.collectAsStateWithLifecycle(initialValue = initial).value
    }

private data class LocalRead<T>(
    val value: T? = null,
    val message: String? = null
)
