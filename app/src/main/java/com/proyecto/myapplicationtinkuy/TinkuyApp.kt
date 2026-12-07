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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
import kotlinx.coroutines.launch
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
    Help, Sync, Favorites, About, Requests, Proposals, ManageProducts, ProducerQuotes
}

internal val LocalProducerMode = staticCompositionLocalOf { false }

private fun Screen.isAvailableInMode(producerMode: Boolean): Boolean = when (this) {
    Screen.ManageProducts, Screen.ProducerQuotes -> producerMode
    Screen.Cart, Screen.OrderDone, Screen.Quote, Screen.QuoteDone,
    Screen.Requests, Screen.Proposals, Screen.Favorites -> !producerMode
    else -> true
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
        val context = LocalContext.current.applicationContext
        val preferences = remember(context) { context.getSharedPreferences("account_usage_mode", 0) }
        var producerMode by remember(ownerId, preferences) {
            mutableStateOf(ownerId != null && preferences.all[ownerId] == true)
        }
        CompositionLocalProvider(LocalProducerMode provides producerMode) {
            SessionScreens(
                repositories, authVm, profileVm, authState, ownerId,
                currentUser?.email.orEmpty(), initialScreen, producerMode
            ) { enabled ->
                if (ownerId != null && authVm.session.value?.uid == ownerId) {
                    preferences.edit().putBoolean(ownerId, enabled).apply()
                    producerMode = enabled
                }
            }
        }
    }
}

@Composable
private fun ProductUnavailable(go: (Screen) -> Unit, back: () -> Unit) = Page(Screen.Detail, go) {
    Column {
        Header("Producto", back = back)
        Text("Producto no disponible.", Modifier.padding(20.dp))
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
    initialScreen: Screen,
    producerMode: Boolean,
    onModeChange: (Boolean) -> Unit
) {
    val productFactory = remember(repositories, ownerId) {
        viewModelFactory { initializer { ProductViewModel(repositories.products) } }
    }
    val productVm: ProductViewModel = viewModel(key = "products-$ownerId", factory = productFactory)
    val catalogState by productVm.uiState.collectAsStateWithLifecycle()
    val catalogProducts = (catalogState as? ProductUiState.Content)?.products.orEmpty()
    val history = localRead(ownerId, repositories.orders::observeParticipantOrders, "los pedidos")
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
    val screen = controller.screen.takeIf { it.isAvailableInMode(producerMode) } ?: Screen.Profile
    val go: (Screen) -> Unit = { destination ->
        if (destination.isAvailableInMode(producerMode) &&
            (ownerId != null || destination !in setOf(Screen.ManageProducts, Screen.ProducerQuotes))) {
            controller.navigate(destination)
        }
    }
    val back: () -> Unit = controller::back
    val openProduct: (com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct) -> Unit = controller::openProduct
    val product = catalogProducts.find { it.id == controller.productId }
    val orders = controller.orders(history.value.orEmpty()).filter {
        ownerId != null && (if (producerMode) it.producerId else it.buyerId) == ownerId
    }
    val buyer = profile.value ?: BuyerProfile("", email = email)
    val favoriteIds = favorites.value.orEmpty()
    val visibleFavorites = catalogProducts.visibleFavorites(favoriteIds)
    val isFavorite = controller.productId in favoriteIds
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
        Screen.Detail -> if (product == null) ProductUnavailable(go, back) else DetailScreen(
            product = product,
            go = go,
            back = back,
            isFavorite = isFavorite,
            canToggleFavorite = !producerMode && favorites.message == null && !controller.busy(MarketplaceWrite.Favorite),
            onToggleFavorite = { controller.setFavorite(product.id, !isFavorite) },
            cartBusy = savingCart,
            actionError = cart.error ?: controller.error(MarketplaceWrite.Favorite),
            canTrade = !producerMode && ownerId != null && product.hasIdentifiedOwner && product.ownerId != ownerId,
            add = { cartVm.change(product.id, 1) { if (controller.screen == Screen.Detail) go(Screen.Cart) } }
        )
        Screen.ManageProducts -> if (producerMode && ownerId != null) {
            val ownedFlow = remember(productVm, ownerId) { productVm.productsOwnedBy(ownerId) }
            val owned by ownedFlow.collectAsStateWithLifecycle(initialValue = emptyList())
            val categories by productVm.categories.collectAsStateWithLifecycle(initialValue = emptyList())
            val error by productVm.actionError.collectAsStateWithLifecycle()
            com.proyecto.myapplicationtinkuy.ui.products.ManageProductsScreen(
                ownerId, buyer.name, owned, categories, error, go, back,
                { draft, id, saved -> productVm.save(draft, id) { saved() } },
                { id -> productVm.deactivate(id, ownerId) }
            )
        } else ProductUnavailable(go, back)
        Screen.Producer -> if (product == null) ProductUnavailable(go, back) else ProducerScreen(product, go, openProduct, catalogProducts)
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
                else -> {
                    val productsById = catalogProducts.associateBy { it.id }
                    val groups = snapshot.items.mapNotNull { line ->
                        productsById[line.productId]?.takeIf { it.hasIdentifiedOwner }?.ownerId
                    }.groupingBy { it }.eachCount()
                    Cart(
                        go, snapshot.items, { item, delta -> cartVm.change(item, delta) }, savingCart,
                        cart.error,
                        blockedProducerGroups = groups.count { it.value > 1 },
                        canConfirm = groups.isEmpty() || groups.any { it.value == 1 },
                        onConfirm = {
                            cartVm.checkout(snapshot.checkoutId) { order ->
                                controller.cartOrderSaved(order)
                            }
                        }
                    )
                }
            }
        }
        Screen.OrderDone -> OrderDone(go)
        Screen.Quote -> if (product == null) ProductUnavailable(go, back) else QuoteScreen(
            product, go, quoteWrite.saving, quoteWrite.error,
            { id, quantity, details ->
                quoteVm.save(id, product, quantity, details) {
                    if (controller.screen == Screen.Quote && controller.productId == product.id) go(Screen.QuoteDone)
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
            history.message,
            title = if (producerMode) "Pedidos recibidos" else "Mis pedidos"
        )

        Screen.Tracking -> {
            val selectedOrder = controller.selectedOrder(orders)
            if (selectedOrder != null) {
                val observeEvents = remember(repositories, selectedOrder.id) {
                    { uid: String -> repositories.orders.observeParticipantEvents(uid, selectedOrder.id) }
                }
                val events = localRead(ownerId, observeEvents, "los eventos del pedido")
                val scope = androidx.compose.runtime.rememberCoroutineScope()
                val transitionError = remember(selectedOrder.id, ownerId) { androidx.compose.runtime.mutableStateOf<String?>(null) }
                TrackingScreen(selectedOrder, go, back, events.value.orEmpty(), events.message,
                    ownerId?.takeIf { BuildConfig.COMMERCIAL_SYNC_ENABLED }, transitionError.value) { next ->
                    if (ownerId != null) scope.launch {
                        transitionError.value = null
                        try {
                            repositories.orders.updateStatus(selectedOrder.id, next, ownerId)
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            transitionError.value = "El pedido cambió o la transición no está permitida."
                        }
                    }
                }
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
            photoPath = buyer.photoPath,
            producerMode = producerMode,
            onModeChange = { enabled ->
                controller.resetForModeChange()
                onModeChange(enabled)
            },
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
        Screen.History -> History(go, producerMode)
        Screen.Notifications -> NotificationsScreen(go, back)
        Screen.Settings -> Settings(go)
        Screen.Help -> Help(go)
        Screen.Sync -> Sync(
            go,
            catalogProducts.size,
            cart.snapshot?.items?.sumOf { it.quantity },
            history.value?.let { orders.size },
            quotes.value?.size?.takeUnless { producerMode },
            if (producerMode || favorites.value == null || catalogState !is ProductUiState.Content) null else visibleFavorites.size
        )
        Screen.Favorites -> FavoritesScreen(
            go, visibleFavorites,
            openProduct, favorites.message
        )
        Screen.About -> About(go)
        Screen.Requests -> QuoteRequestsScreen(go, quotes.value.orEmpty(), quotes.message, back)
        Screen.Proposals, Screen.ProducerQuotes -> ProposalsRoute(
            ownerId, repositories, orders, go, controller::openOrder, dismissed.value.orEmpty(), producerMode
        )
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
