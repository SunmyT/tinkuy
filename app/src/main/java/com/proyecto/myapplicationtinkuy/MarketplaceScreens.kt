package com.proyecto.myapplicationtinkuy

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.proyecto.myapplicationtinkuy.Product.Alpaca
import com.proyecto.myapplicationtinkuy.Product.Ceramic
import com.proyecto.myapplicationtinkuy.Product.Retablo
import com.proyecto.myapplicationtinkuy.Product.Sheep
import com.proyecto.myapplicationtinkuy.ui.theme.MyApplicationTinkuyTheme
import com.proyecto.myapplicationtinkuy.ui.screens.login.LoginScreen
import com.proyecto.myapplicationtinkuy.ui.screens.welcome.WelcomeScreen
import com.proyecto.myapplicationtinkuy.ui.screens.login.RegisterScreen
import com.proyecto.myapplicationtinkuy.ui.screens.login.PasswordScreen
import com.proyecto.myapplicationtinkuy.ui.screens.login.VerifyScreen
import com.proyecto.myapplicationtinkuy.ui.screens.login.ForgotPasswordScreen
import com.proyecto.myapplicationtinkuy.ui.screens.HomeScreen
import com.proyecto.myapplicationtinkuy.ui.components.Grid
import com.proyecto.myapplicationtinkuy.ui.components.Thumb
import com.proyecto.myapplicationtinkuy.ui.screens.NotificationsScreen
import com.proyecto.myapplicationtinkuy.ui.components.Page
import com.proyecto.myapplicationtinkuy.ui.components.Header
import com.proyecto.myapplicationtinkuy.ui.order.OrderFilter
import com.proyecto.myapplicationtinkuy.model.order.ShopOrderItem
import com.proyecto.myapplicationtinkuy.model.order.formatCents
import com.proyecto.myapplicationtinkuy.ui.order.OrdersScreen
import com.proyecto.myapplicationtinkuy.ui.order.TrackingScreen
import com.proyecto.myapplicationtinkuy.ui.screens.CatalogScreen
import com.proyecto.myapplicationtinkuy.ui.screens.DetailScreen
import com.proyecto.myapplicationtinkuy.ui.components.Avatar
import com.proyecto.myapplicationtinkuy.ui.components.BlackButton
import com.proyecto.myapplicationtinkuy.ui.components.Tabs
import com.proyecto.myapplicationtinkuy.ui.screens.ProducerScreen
import com.proyecto.myapplicationtinkuy.ui.theme.AppBackground
import com.proyecto.myapplicationtinkuy.ui.theme.Ink
import com.proyecto.myapplicationtinkuy.ui.theme.Line
import com.proyecto.myapplicationtinkuy.ui.theme.Muted
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.proyecto.myapplicationtinkuy.ui.auth.AuthViewModel

import com.proyecto.myapplicationtinkuy.ui.products.ProductViewModel


@Composable
internal fun Cart(
    go: (Screen) -> Unit,
    snapshot: com.proyecto.myapplicationtinkuy.model.cart.CartSnapshot,
    changeQuantity: (String, Int) -> Unit,
    isSaving: Boolean,
    orderError: String?,
    back: () -> Unit,
    onConfirm: () -> Unit
) = Page(Screen.Cart, go) {
    val canConfirm = snapshot.checkoutProducts.isNotEmpty()
    Column(Modifier.fillMaxSize()) {
        Header("Carrito", back = back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            snapshot.items.forEach { item ->
                val pending = item.productId in snapshot.pendingProducts
                val stock = snapshot.available[item.productId] ?: 0
                CartLine(item, !isSaving && !pending, stock, pending, item.productId in snapshot.rejectedProducts,
                    { changeQuantity(item.productId, -1) }, { changeQuantity(item.productId, 1) },
                    { changeQuantity(item.productId, -item.quantity) })
                HorizontalDivider(color = Line)
            }
        }
        val total = snapshot.items.filter { it.productId in snapshot.checkoutProducts }
            .sumOf { it.quantity.toLong() * it.unitPriceCents }
        Row(Modifier.fillMaxWidth().padding(horizontal = 35.dp), horizontalArrangement = Arrangement.SpaceBetween) { Text("Total a confirmar", fontSize = 20.sp); Text(formatCents(total), fontSize = 23.sp) }
        Spacer(Modifier.height(24.dp))
        if (snapshot.blockedProducerGroups > 0) {
            Text(
                if (canConfirm) "Solo se enviarán los pedidos con una línea por productor. Los demás productos seguirán en el carrito."
                else "Estos grupos tienen varias líneas por productor. Esta versión solo confirma una línea por pedido. Tus productos seguirán en el carrito.",
                modifier = Modifier.padding(horizontal = 23.dp, vertical = 8.dp),
                color = Muted
            )
        }
        OrderFeedback(orderError ?: snapshot.checkoutError)
        BlackButton(
            if (isSaving) "Guardando…" else "Confirmar",
            Modifier.fillMaxWidth().padding(horizontal = 23.dp),
            enabled = !isSaving && canConfirm,
            action = onConfirm
        )
        Spacer(Modifier.height(18.dp))
    }
}

@Composable
internal fun EmptyCart(go: (Screen) -> Unit, back: () -> Unit) = Page(Screen.Cart, go) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Header("Carrito", back = back)
        Box(
            Modifier.padding(top = 24.dp, bottom = 16.dp).size(88.dp).background(AccentSoft, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            TinkuyIcon(AppIcon.Cart, Modifier.size(42.dp), Accent)
        }
        Text("Tu carrito está vacío", color = Ink, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
        Text("Selecciona los productos que deseas adquirir para", color = Color(0xFF676767), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)); Text("añadirlo al carrito", color = Color(0xFF676767), fontSize = 12.sp)
        Spacer(Modifier.height(27.dp)); BlackButton("Volver al Inicio", Modifier.width(214.dp)) { go(Screen.Home) }; Spacer(Modifier.weight(1f))
    }
}

@Composable
internal fun OrderDone(go: (Screen) -> Unit) = Page(Screen.OrderDone, go) {
    Success("Pedido registrado", "La solicitud se guardó en este dispositivo. Las líneas se retiran del carrito tras la confirmación.", "Ver mis pedidos") {
        go(Screen.Orders)
    }
}

@Composable
internal fun Profile(
    go: (Screen) -> Unit,
    name: String,
    email: String,
    onLogout: () -> Unit,
    photoPath: String? = null,
    producerMode: Boolean,
    onModeChange: (Boolean) -> Unit
) = Page(Screen.Profile, go) {
    var confirmingMode by rememberSaveable { mutableStateOf(false) }
    var modeMessage by rememberSaveable { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(32.dp)); Avatar(Modifier.size(106.dp), photoPath = photoPath); Spacer(Modifier.height(9.dp)); Text(name, fontSize = 18.sp, fontWeight = FontWeight.Bold); Text(email, color = Muted, fontSize = 14.sp); Spacer(Modifier.height(14.dp))
        Menu("♙", "Mi cuenta") { go(Screen.Account) }
        if (producerMode) {
            Menu("▤", "Mis productos") { go(Screen.ManageProducts) }
            Menu("▤", "Pedidos recibidos") { go(Screen.Orders) }
            Menu("≡", "Solicitudes recibidas") { go(Screen.ProducerQuotes) }
        } else {
            Menu("♡", "Favoritos") { go(Screen.Favorites) }
            Menu("▤", "Mis pedidos") { go(Screen.Orders) }
        }
        Menu("≡", "Historial Comercial") { go(Screen.History) }
        Menu("♟", "Notificaciones") { go(Screen.Notifications) }
        Menu("⚙", "Configuración") { go(Screen.Settings) }
        Menu("♧", "Ayuda") { go(Screen.Help) }
        Spacer(Modifier.height(24.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 33.dp).clip(RoundedCornerShape(7.dp))
            .background(Color(0xFFFAFAFA)).clickable { confirmingMode = true }.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("✿", fontSize = 30.sp)
            Column(Modifier.padding(start = 10.dp)) {
                Text(if (producerMode) "Modo productor" else "¿Eres productor?", fontSize = 13.sp)
                Text(if (producerMode) "Volver al modo comprador" else "Activar modo productor", color = Muted)
            }
        }
        modeMessage?.let { Text(it, Modifier.padding(horizontal = 33.dp, vertical = 8.dp), color = Accent) }
        Text("⇥ Log Out", Modifier.fillMaxWidth().padding(35.dp, 20.dp).clickable { onLogout() }, color = Color.Red, fontSize = 16.sp)
    }
    if (confirmingMode) AlertDialog(
        onDismissRequest = { confirmingMode = false },
        title = { Text(if (producerMode) "Volver al modo comprador" else "Activar modo productor") },
        text = {
            Text(if (producerMode) "Tus productos y ventas se conservarán en la misma cuenta."
            else "Con esta misma cuenta podrás publicar productos, responder cotizaciones y gestionar ventas.")
        },
        confirmButton = {
            TextButton(onClick = {
                confirmingMode = false
                modeMessage = if (producerMode) "Volviste al modo comprador." else "Modo productor activado correctamente."
                onModeChange(!producerMode)
            }) { Text("Confirmar") }
        },
        dismissButton = { TextButton(onClick = { confirmingMode = false }) { Text("Cancelar") } }
    )
}

@Composable
internal fun History(go: (Screen) -> Unit, producerMode: Boolean, back: () -> Unit) = Page(Screen.History, go) {
    Column(Modifier.fillMaxSize()) {
        Header("Historial comercial", back = back)
        Text("Aquí encontrarás las operaciones comerciales\nen las que participas.", Modifier.padding(26.dp, 23.dp), color = Color(0xFF616161), fontSize = 14.sp, lineHeight = 26.sp)
        if (producerMode) {
            Menu("♙", "Solicitudes recibidas y propuestas enviadas", 30.dp) { go(Screen.ProducerQuotes) }
        } else {
            Menu("♙", "Solicitudes de cotización", 30.dp) { go(Screen.Requests) }
            Menu("▤", "Propuestas recibidas", 30.dp) { go(Screen.Proposals) }
        }
        Menu("⚙", if (producerMode) "Pedidos recibidos" else "Pedidos realizados", 30.dp) { go(Screen.Orders) }
    }
}

@Composable
internal fun Settings(go: (Screen) -> Unit, back: () -> Unit) = Page(Screen.Settings, go) {
    Column(Modifier.fillMaxSize()) {
        Header("Configuración", back = back); Text("Gestiona tu información en Tinkuy", Modifier.padding(27.dp, 26.dp), color = Color(0xFF616161), fontSize = 14.sp)
        Menu("↔", "Datos en el dispositivo", 30.dp) { go(Screen.Sync) }; Menu("ⓘ", "Acerca de Tinkuy", 30.dp) { go(Screen.About) }
        Text("Puedes consultar los datos guardados sin conexión.", Modifier.padding(30.dp, 18.dp), color = Muted, fontSize = 14.sp)
    }
}

@Composable
internal fun Help(go: (Screen) -> Unit, back: () -> Unit) = Page(Screen.Help, go) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Header("Ayuda", back = back); Text("Soporte para tu cuenta en Tinkuy", Modifier.padding(27.dp, 27.dp, 27.dp, 35.dp), color = Color(0xFF616161), fontSize = 14.sp)
        Text("Antes de contactarnos", Modifier.padding(27.dp, 7.dp), fontSize = 15.sp, fontWeight = FontWeight.Bold)
        HelpLine("⌁", "Revisa tu conexión", "Iniciar sesión requiere internet.")
        HelpLine("↔", "Consulta tus datos locales", "Puedes abrir los pedidos y las cotizaciones guardados sin conexión.")
        HelpLine("⟳", "Reinicia la aplicación", "Ciérrala y vuelve a abrirla.")
    }
}

@Composable
internal fun Sync(
    go: (Screen) -> Unit,
    back: () -> Unit,
    productCount: Int,
    cartCount: Int?,
    orderCount: Int?,
    quoteCount: Int?,
    favoriteCount: Int?
) = Page(Screen.Sync, go) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
        Header("Datos en el dispositivo", back = back)
        Text(
            "La información de esta cuenta se guarda en este dispositivo. La sincronización con el servidor aún no está disponible.",
            Modifier.padding(vertical = 16.dp), color = Muted
        )
        InfoPair("Productos del catálogo", productCount.toString())
        InfoPair("Unidades en el carrito", cartCount?.toString() ?: "—")
        InfoPair("Pedidos", orderCount?.toString() ?: "—")
        InfoPair("Cotizaciones", quoteCount?.toString() ?: "—")
        InfoPair("Favoritos", favoriteCount?.toString() ?: "—")
    }
}

@Composable
internal fun About(go: (Screen) -> Unit, back: () -> Unit) = Page(Screen.About, go) {
    var showCredits by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Header("Acerca de Tinkuy", back = back)
        Box(Modifier.size(60.dp).clip(RoundedCornerShape(6.dp)).background(Green), contentAlignment = Alignment.Center) { Text("T", color = Color.White, fontSize = 35.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(12.dp)); Text("Tinkuy", fontWeight = FontWeight.Bold, fontSize = 14.sp); Spacer(Modifier.height(10.dp)); Text("Marketplace que conecta a compradores", color = Color(0xFF5D5D5D), fontSize = 11.sp); Spacer(Modifier.height(9.dp)); Text("con artesanos, y te permite consultar tu", color = Color(0xFF5D5D5D), fontSize = 11.sp); Spacer(Modifier.height(9.dp)); Text("información aun sin conexión.", color = Color(0xFF5D5D5D), fontSize = 11.sp); Spacer(Modifier.height(36.dp))
        InfoPair("Versión", "1.0.0"); InfoPair("Perfil actual", "Comprador"); InfoPair("Modo sin conexión", "Disponible"); Menu("", "Términos y condiciones", 0.dp) {}; Menu("", "Políticas de privacidad", 0.dp) {}
        Menu("", "Créditos de las fotografías", 0.dp) { showCredits = true }
    }
    if (showCredits) PhotoCredits { showCredits = false }
}

private data class PhotoCredit(val author: String, val source: String, val license: String, val licenseUrl: String)

private val photoCredits = listOf(
    PhotoCredit("Eugenia Remark · Suéter crema",
        "https://www.pexels.com/photo/a-cream-sweater-hanging-on-a-clothes-hanger-13918752/",
        "Licencia de Pexels", "https://www.pexels.com/license/"),
    PhotoCredit("Jorgeluishp · Cerámica de Chulucanas",
        "https://commons.wikimedia.org/wiki/File:Ceramica-chulucanas.jpg",
        "CC BY-SA 4.0", "https://creativecommons.org/licenses/by-sa/4.0/"),
    PhotoCredit("Anna.Massini · Suéter tejido a mano",
        "https://commons.wikimedia.org/wiki/File:Maglione_realizzato_con_i_ferri.jpg",
        "CC BY 4.0", "https://creativecommons.org/licenses/by/4.0/"),
    PhotoCredit("EduardoZambrano · Retablo ayacuchano",
        "https://commons.wikimedia.org/wiki/File:Retablo_ayacuchano_(38621536495).jpg",
        "CC BY-SA 2.0", "https://creativecommons.org/licenses/by-sa/2.0/"),
    PhotoCredit("Annerella · Café peruano en grano",
        "https://commons.wikimedia.org/wiki/File:Peruvian_Coffee_Beans.jpg",
        "CC BY-SA 3.0", "https://creativecommons.org/licenses/by-sa/3.0/")
)

@Composable
internal fun PhotoCredits(dismiss: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Créditos de las fotografías") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Imágenes referenciales. Se muestran recortadas para ajustarse a la pantalla.")
                photoCredits.forEach { credit ->
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Line)
                    Text(credit.author)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { uriHandler.openUri(credit.source) }) { Text("Fuente") }
                        TextButton(onClick = { uriHandler.openUri(credit.licenseUrl) }) { Text(credit.license) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text("Cerrar") } }
    )
}

private val demoProposals = listOf(
    ShopOrderItem(Alpaca, 4),
    ShopOrderItem(Sheep, 2),
    ShopOrderItem(Retablo, 2)
)

@Composable
internal fun Proposals(
    go: (Screen) -> Unit,
    handled: Set<String>,
    isSaving: Boolean,
    orderError: String?,
    onAccept: (ShopOrderItem) -> Unit,
    onReject: (ShopOrderItem) -> Unit
) = Page(Screen.Proposals, go) {
    var selected by rememberSaveable { mutableStateOf<ShopOrderItem?>(null) }
    val proposals = demoProposals.filter { it.product.name !in handled }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Header("Propuestas recibidas") { go(Screen.History) }
        Text("Propuestas de ejemplo", Modifier.padding(horizontal = 24.dp), color = Muted)
        OrderFeedback(orderError)
        if (proposals.isEmpty()) {
            Text("No tienes propuestas por revisar.", Modifier.padding(24.dp), color = Muted)
        }
        proposals.forEach { item ->
            Proposal(item, !isSaving, { selected = item }, { onAccept(item) }, { onReject(item) })
        }
    }
    selected?.let { item ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(item.product.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(item.product.maker)
                    Text("Cantidad: " + item.quantity)
                    Text("Precio por unidad: " + formatCents(item.unitPriceCents))
                    Text("Total: " + formatCents(item.subtotalCents), fontWeight = FontWeight.SemiBold)
                }
            },
            confirmButton = {
                TextButton(enabled = !isSaving, onClick = {
                    selected = null
                    onAccept(item)
                }) { Text("Aceptar propuesta") }
            },
            dismissButton = { TextButton(onClick = { selected = null }) { Text("Cerrar") } }
        )
    }
}

@Composable
private fun OrderFeedback(error: String?) {
    if (error != null) {
        Text(error, Modifier.padding(horizontal = 23.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun CartLine(
    item: ShopOrderItem, enabled: Boolean, stock: Int, pending: Boolean, rejected: Boolean,
    down: () -> Unit, up: () -> Unit, remove: () -> Unit
) {
    Row(Modifier.fillMaxWidth().heightIn(min = 113.dp), verticalAlignment = Alignment.CenterVertically) {
        if (item.product.name == item.productId) Thumb(item.product, Modifier.size(86.dp))
        Column(Modifier.padding(start = 16.dp).weight(1f)) {
            Text(item.productName, fontSize = 14.sp)
            Text(formatCents(item.unitPriceCents), fontSize = 13.sp, color = Muted)
            Text(when {
                pending -> "Confirmación pendiente"
                item.quantity > stock -> "Stock insuficiente. Disponibles: $stock"
                rejected -> "Compra rechazada. Ajusta esta línea para volver a incluirla."
                else -> "Disponibles: $stock"
            }, fontSize = 12.sp, color = Muted)
            if (!pending) TextButton(enabled = enabled, onClick = remove) { Text("Eliminar") }
        }
        Row(Modifier.padding(end = 17.dp), verticalAlignment = Alignment.CenterVertically) {
            CountButton("−", enabled, down)
            Text(item.quantity.toString(), Modifier.padding(horizontal = 13.dp), fontSize = 16.sp)
            CountButton("+", enabled && item.quantity < stock, up)
        }
    }
}

@Composable
private fun CountButton(label: String, enabled: Boolean, action: () -> Unit) =
    Text(
        label,
        Modifier.size(36.dp).background(Color(0xFFF3F3F3)).clickable(enabled = enabled, onClick = action),
        color = if (enabled) Ink else Muted,
        fontSize = 21.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center
    )

@Composable
internal fun Success(title: String, text: String, actionLabel: String, action: () -> Unit) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(title, fontSize = 26.sp); Spacer(Modifier.height(20.dp)); Box(Modifier.size(101.dp).clip(RoundedCornerShape(11.dp)).background(Color.Black), contentAlignment = Alignment.Center) { Text("✓", Modifier.padding(bottom = 13.dp), color = Color.White, fontSize = 85.sp) }
        Spacer(Modifier.height(23.dp)); Text(text, color = Color(0xFF6C6C6C), fontSize = 13.sp, lineHeight = 24.sp, textAlign = TextAlign.Center); Spacer(Modifier.height(18.dp)); BlackButton(actionLabel, Modifier.width(214.dp), action = action)
    }
}

@Composable
internal fun Menu(icon: String, label: String, margin: Dp = 33.dp, action: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = margin).heightIn(min = 58.dp).clickable(onClick = action),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val vector = when (icon) {
            "♙" -> AppIcon.Profile
            "▤" -> AppIcon.Package
            "♟" -> AppIcon.Bell
            else -> null
        }
        if (vector != null) {
            TinkuyIcon(vector, tint = Accent)
            Spacer(Modifier.width(14.dp))
        } else if (icon.isNotEmpty()) {
            Text(icon, Modifier.width(38.dp), color = Accent, fontSize = 22.sp)
        }
        Text(label, Modifier.weight(1f), color = Ink, fontSize = 16.sp)
        TinkuyIcon(AppIcon.ChevronRight, Modifier.size(18.dp), Muted)
    }
    HorizontalDivider(Modifier.padding(horizontal = margin), color = Line)
}

@Composable
internal fun HelpLine(icon: String, title: String, detail: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 34.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(icon, Modifier.size(36.dp).clip(RoundedCornerShape(7.dp)).background(Color(0xFFE1E1E1)).padding(top = 4.dp), fontSize = 25.sp, textAlign = TextAlign.Center)
        Column(Modifier.padding(start = 10.dp)) { Text(title, fontSize = 16.sp); Text(detail, fontSize = 13.sp, fontStyle = FontStyle.Italic, lineHeight = 20.sp) }
    }; Divider(Modifier.padding(horizontal = 31.dp), color = Line)
}

@Composable
internal fun InfoPair(label: String, value: String) = Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(label, fontSize = 16.sp); Text(value, color = Color(0xFF656565), fontSize = 16.sp)
}

@Composable
private fun Proposal(item: ShopOrderItem, enabled: Boolean, open: () -> Unit, accept: () -> Unit, reject: () -> Unit) {
    val product = item.product
    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Thumb(product, Modifier.size(69.dp).clip(RoundedCornerShape(12.dp)))
            Column(Modifier.weight(1f)) {
                Text(product.title, fontSize = 17.sp)
                Text(product.maker, color = Muted, fontSize = 12.sp)
                Text(item.quantity.toString() + " unid.", fontSize = 14.sp)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BlackButton("Confirmar", Modifier.weight(1f), enabled = enabled, action = accept)
            OutlinedButton(onClick = reject, enabled = enabled, modifier = Modifier.weight(1f).height(47.dp)) { Text("Rechazar") }
        }
        TextButton(onClick = open, modifier = Modifier.align(Alignment.End)) { Text("Ver detalle") }
        HorizontalDivider(Modifier.padding(top = 8.dp), color = Line)
    }
}
