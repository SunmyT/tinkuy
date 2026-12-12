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
import com.proyecto.myapplicationtinkuy.ui.cart.CartScreen
import com.proyecto.myapplicationtinkuy.ui.cart.EmptyCartScreen
import com.proyecto.myapplicationtinkuy.ui.quote.QuoteViewModel

internal val Accent = Color(0xFF17594D)
internal val AccentSoft = Color(0xFFE4F0EA)
internal val Green = Color(0xFF4CAF50)
internal val Blue = Color(0xFF1781F7)

internal enum class Screen {
    Welcome, Login, Register, Password, Verify, Forgot,
    Home, Catalog, Detail, Producer, Cart, OrderDone, Quote, QuoteDone,
    Orders, Tracking, Profile, Account, History, Notifications, NotificationInbox, NotificationRequest, NotificationProposal, Settings,
    Help, Sync, Favorites, About, Requests, Proposals, ManageProducts, ProducerQuotes
}

internal val LocalProducerMode = staticCompositionLocalOf { false }

// Comprueba si se puede abrir la pantalla desde el modo activo.
private fun Screen.isAvailableInMode(producerMode: Boolean): Boolean = when (this) {
    Screen.ManageProducts, Screen.ProducerQuotes -> producerMode
    Screen.Cart, Screen.OrderDone, Screen.Quote, Screen.QuoteDone,
    Screen.Requests, Screen.Proposals, Screen.Favorites -> !producerMode
    else -> true
}

@Composable
// Configura la navegación y muestra la pantalla que corresponde al estado de la sesión.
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
// Muestra que el producto no está disponible y permite volver.
private fun ProductUnavailable(go: (Screen) -> Unit, back: () -> Unit) = Page(Screen.Detail, go) {
    Column {
        Header("Producto", back = back)
        Text("Producto no disponible.", Modifier.padding(20.dp))
    }
}

@Composable
// Organiza las pantallas y las operaciones comerciales de la cuenta activa.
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
        viewModelFactory { initializer { ProductViewModel(repositories.products, repositories.replenishStock) } }
    }
    val productVm: ProductViewModel = viewModel(key = "products-$ownerId", factory = productFactory)
    val rawCatalogState by productVm.uiState.collectAsStateWithLifecycle()
    val categories by productVm.categories.collectAsStateWithLifecycle(initialValue = emptyList())
    val rawCatalogProducts = (rawCatalogState as? ProductUiState.Content)?.products.orEmpty()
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
    val rawProduct = rawCatalogProducts.find { it.id == controller.productId }
    val publicUid = when (screen) {
        Screen.Detail -> rawProduct?.takeIf { it.hasIdentifiedOwner }?.ownerId
        Screen.Producer -> controller.routeId.ifBlank { rawProduct?.ownerId.orEmpty() }.takeIf { it.isNotBlank() }
        else -> null
    }
    val producerIds = remember(rawCatalogProducts, publicUid) {
        rawCatalogProducts.asSequence().filter { it.hasIdentifiedOwner }.map { it.ownerId }.toSet() +
            listOfNotNull(publicUid)
    }
    val producerProfiles = remember(repositories, producerIds) {
        repositories.publicProducers?.observe(producerIds) ?: flowOf(emptyMap())
    }.collectAsStateWithLifecycle(initialValue = emptyMap()).value
    val catalogProducts = remember(rawCatalogProducts, producerProfiles) {
        rawCatalogProducts.map { item ->
            // Obtiene el nombre y la ubicación pública del perfil que coincide con el UID del producto.
            val producer = producerProfiles[item.ownerId]
            item.copy(producer = producer?.name.orEmpty(), producerLocation = producer?.location.orEmpty())
        }
    }
    val productsById = remember(catalogProducts) { catalogProducts.associateBy { it.id } }
    val displayedQuotes = remember(quotes.value, productsById) {
        quotes.value.orEmpty().map { quote ->
            val name = productsById[quote.productId]?.producer.orEmpty()
            if (name.isBlank()) quote else quote.copy(producer = name)
        }
    }
    val catalogState = (rawCatalogState as? ProductUiState.Content)?.copy(products = catalogProducts) ?: rawCatalogState
    val product = catalogProducts.find { it.id == controller.productId }
    val producerProfile = publicUid?.let(producerProfiles::get)
    val canTrade = product != null && !producerMode && ownerId != null &&
        product.hasIdentifiedOwner && product.ownerId != ownerId && product.unit.isNotBlank() &&
        categories.any { it.id == product.categoryId && it.isActive }
    val orders = controller.orders(history.value.orEmpty()).filter {
        if (BuildConfig.COMMERCIAL_SYNC_ENABLED && it.syncStatus == com.proyecto.myapplicationtinkuy.sync.SyncStatus.PENDING_CREATE) {
            return@filter false
        }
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
        Screen.Login -> LoginScreen(
            state = authState,
            onLogin = authVm::login,
            onForgotPassword = { go(Screen.Forgot) },
            onRegister = { go(Screen.Register) }
        )
        Screen.Register -> RegisterScreen(
            onBack = back,
            onNext = { n, s, e, p ->
                authVm.saveRegistration(n, s, e, p)
                go(Screen.Password)
            }
        )
        Screen.Password -> PasswordScreen(
            state = authState,
            onBack = back,
            onCreateAccount = authVm::register
        )
        Screen.Verify -> VerifyScreen(
            state = authState,
            email = email,
            onBack = authVm::logout,
            onVerify = authVm::checkVerified,
            onResend = authVm::resendVerification
        )
        Screen.Forgot -> ForgotPasswordScreen(
            state = authState,
            onBack = back,
            onSendInstructions = { email -> authVm.resetPassword(email) },
            onBackToLogin = { go(Screen.Login) }
        )
        Screen.Home -> {
            val sales by remember(repositories) { repositories.soldUnits() }
                .collectAsStateWithLifecycle(initialValue = emptyMap())
            HomeScreen(
                go, controller.homeCategory, { controller.homeCategory = it }, controller.homeQuery, { controller.homeQuery = it },
                openProduct, catalogState, productVm::retry, profile.value?.name.orEmpty(), sales
            )
        }
        Screen.Catalog -> CatalogScreen(
            go, controller.catalogCategory, { controller.catalogCategory = it }, controller.catalogQuery, { controller.catalogQuery = it },
            openProduct, catalogState, productVm::retry
        )
        Screen.Detail -> if (product == null) ProductUnavailable(go, back) else DetailScreen(
            product = product,
            producerProfile = producerProfile,
            reviews = repositories.reviews,
            go = go,
            openProducer = { controller.navigate(Screen.Producer, product.ownerId) },
            back = back,
            isFavorite = isFavorite,
            canToggleFavorite = !producerMode && favorites.message == null && !controller.busy(MarketplaceWrite.Favorite),
            onToggleFavorite = { controller.setFavorite(product.id, !isFavorite) },
            cartBusy = savingCart,
            actionError = cart.error ?: controller.error(MarketplaceWrite.Favorite),
            canTrade = canTrade,
            canAdd = (cart.snapshot?.items?.firstOrNull { it.productId == product.id }?.quantity ?: 0) <
                product.stock.coerceIn(0, 999) && cart.snapshot?.pendingProducts?.contains(product.id) != true,
            add = { cartVm.change(product.id, 1) { if (controller.screen == Screen.Detail) go(Screen.Cart) } }
        )
        Screen.ManageProducts -> if (producerMode && ownerId != null) {
            val ownedFlow = remember(productVm, ownerId) { productVm.productsOwnedBy(ownerId) }
            val owned by ownedFlow.collectAsStateWithLifecycle(initialValue = emptyList())
            val error by productVm.actionError.collectAsStateWithLifecycle()
            com.proyecto.myapplicationtinkuy.ui.products.ManageProductsScreen(
                ownerId, owned, categories, error, go, back,
                { draft, id, saved -> productVm.save(draft, id) { saved() } },
                { id, active -> productVm.setActive(id, ownerId, active) },
                productVm.canReplenish,
                productVm.replenishing.collectAsStateWithLifecycle().value,
                productVm::clearActionError,
                { id, operation, quantity, saved -> productVm.replenish(ownerId, id, operation, quantity, saved) }
            )
        } else ProductUnavailable(go, back)
        Screen.Producer -> if (publicUid == null) ProductUnavailable(go, back) else ProducerScreen(
            publicUid, product?.takeIf { it.ownerId == publicUid }, producerProfile,
            go, openProduct, catalogProducts, back, repositories.reviews
        )
        Screen.Cart -> {
            val snapshot = cart.snapshot
            when {
                snapshot == null -> Page(Screen.Cart, go) {
                    Column {
                        Header("Carrito", back = back)
                        Text(cart.error ?: "Inicia sesión para ver tu carrito.", Modifier.padding(20.dp))
                    }
                }
                snapshot.items.isEmpty() -> EmptyCartScreen(go, back)
                else -> {
                    CartScreen(
                        go, snapshot.copy(productDetails = snapshot.productDetails.mapValues { (id, item) ->
                            item.copy(producer = productsById[id]?.producer.orEmpty())
                        }), { item, delta -> cartVm.change(item, delta) }, savingCart,
                        cart.error, back,
                        onConfirm = {
                            cartVm.checkout(snapshot.checkoutId) { order ->
                                if (!BuildConfig.COMMERCIAL_SYNC_ENABLED) controller.cartOrderSaved(order)
                            }
                        }
                    )
                }
            }
        }
        Screen.OrderDone -> OrderDone(go)
        Screen.Quote -> if (product == null || !canTrade) ProductUnavailable(go, back) else QuoteScreen(
            product, go, back, quoteWrite.saving, quoteWrite.error,
            { id, quantity, details ->
                val origin = controller.history
                quoteVm.save(id, product, quantity, details) { savedId ->
                    if (controller.history === origin) {
                        controller.complete(Screen.QuoteDone, savedId)
                    }
                }
            }
        )
        Screen.QuoteDone -> QuoteSavedScreen(go, back, displayedQuotes.find { it.requestId == controller.routeId })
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
                    ownerId?.takeIf {
                        BuildConfig.COMMERCIAL_SYNC_ENABLED &&
                            it == (if (producerMode) selectedOrder.producerId else selectedOrder.buyerId)
                    }, transitionError.value, producerView = producerMode, products = catalogProducts, reviews = repositories.reviews) { next ->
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
                go, back, buyer, email, profileWrite?.saving == true,
                profileWrite?.error, { if (ownerId != null) profileVm.save(ownerId, it) }, profile.message
            )
        }
        Screen.History -> History(go, producerMode, back)
        Screen.Notifications -> NotificationsScreen(go, back)
        Screen.NotificationInbox -> if (ownerId != null) {
            val ownedFlow = remember(productVm, ownerId) { productVm.productsOwnedBy(ownerId) }
            val owned by ownedFlow.collectAsStateWithLifecycle(initialValue = emptyList())
            com.proyecto.myapplicationtinkuy.ui.screens.NotificationInbox(
                ownerId, producerMode, repositories, (catalogProducts + owned).associate { it.id to it.name },
                go, back, controller::navigate
            )
        }
        Screen.NotificationRequest, Screen.NotificationProposal -> if (ownerId != null) {
            val ownedFlow = remember(productVm, ownerId) { productVm.productsOwnedBy(ownerId) }
            val owned by ownedFlow.collectAsStateWithLifecycle(initialValue = emptyList())
            com.proyecto.myapplicationtinkuy.ui.quote.NotificationRecordRoute(
                screen, controller.routeId, ownerId, producerMode, repositories,
                (catalogProducts + owned).associateBy { it.id }, orders,
                { order -> controller.complete(Screen.Tracking, order.id) },
                dismissed.value.orEmpty(), displayedQuotes, go, back
            )
        }
        Screen.Settings -> Settings(go, back)
        Screen.Help -> Help(go, back)
        Screen.Sync -> Sync(
            go, back,
            catalogProducts.size,
            cart.snapshot?.items?.sumOf { it.quantity },
            history.value?.let { orders.size },
            quotes.value?.size?.takeUnless { producerMode },
            if (producerMode || favorites.value == null || catalogState !is ProductUiState.Content) null else visibleFavorites.size
        )
        Screen.Favorites -> FavoritesScreen(
            go, back, visibleFavorites,
            openProduct, favorites.message
        )
        Screen.About -> About(go, back)
        Screen.Requests -> QuoteRequestsScreen(go, displayedQuotes, quotes.message, back) { id ->
            controller.navigate(Screen.NotificationRequest, id)
        }
        Screen.Proposals, Screen.ProducerQuotes -> {
            val ownedFlow = remember(productVm, ownerId) { ownerId?.let(productVm::productsOwnedBy) }
            val owned = ownedFlow?.collectAsStateWithLifecycle(initialValue = emptyList())?.value.orEmpty()
            ProposalsRoute(
                ownerId, repositories, orders, go, controller::openOrder, dismissed.value.orEmpty(),
                producerMode, back, catalogProducts + owned, controller::navigate
            )
        }
    }
}

@Composable
// Lee los datos de la cuenta y expone un estado que la pantalla puede observar.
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
