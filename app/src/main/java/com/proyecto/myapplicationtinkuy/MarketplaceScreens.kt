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
// Muestra el resultado del pedido y el acceso a su historial.
internal fun OrderDone(go: (Screen) -> Unit) = Page(Screen.OrderDone, go) {
    Success("Pedido registrado", "La solicitud se guardó en este dispositivo. Las líneas se retiran del carrito tras la confirmación.", "Ver mis pedidos") {
        go(Screen.Orders)
    }
}

@Composable
// Muestra el formulario de gestión del perfil de la cuenta.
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
// Muestra el historial que corresponde a la cuenta actual.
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
// Muestra las opciones de configuración disponibles para la cuenta.
internal fun Settings(go: (Screen) -> Unit, back: () -> Unit) = Page(Screen.Settings, go) {
    Column(Modifier.fillMaxSize()) {
        Header("Configuración", back = back); Text("Gestiona tu información en Tinkuy", Modifier.padding(27.dp, 26.dp), color = Color(0xFF616161), fontSize = 14.sp)
        Menu("↔", "Datos en el dispositivo", 30.dp) { go(Screen.Sync) }; Menu("ⓘ", "Acerca de Tinkuy", 30.dp) { go(Screen.About) }
        Text("Puedes consultar los datos guardados sin conexión.", Modifier.padding(30.dp, 18.dp), color = Muted, fontSize = 14.sp)
    }
}

@Composable
// Muestra las opciones de ayuda que ofrece la aplicación.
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
// Muestra el estado de sincronización y sus opciones de recuperación.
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
// Abre la pantalla con la información del proyecto.
internal fun About(go: (Screen) -> Unit, back: () -> Unit) = Page(Screen.About, go) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Header("Acerca de Tinkuy", back = back)
        Box(Modifier.size(60.dp).clip(RoundedCornerShape(6.dp)).background(Green), contentAlignment = Alignment.Center) { Text("T", color = Color.White, fontSize = 35.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(12.dp)); Text("Tinkuy", fontWeight = FontWeight.Bold, fontSize = 14.sp); Spacer(Modifier.height(10.dp)); Text("Marketplace que conecta a compradores", color = Color(0xFF5D5D5D), fontSize = 11.sp); Spacer(Modifier.height(9.dp)); Text("con artesanos, y te permite consultar tu", color = Color(0xFF5D5D5D), fontSize = 11.sp); Spacer(Modifier.height(9.dp)); Text("información aun sin conexión.", color = Color(0xFF5D5D5D), fontSize = 11.sp); Spacer(Modifier.height(36.dp))
        InfoPair("Versión", "1.0.0"); InfoPair("Perfil actual", if (LocalProducerMode.current) "Productor" else "Comprador"); InfoPair("Modo sin conexión", "Disponible"); Menu("", "Términos y condiciones", 0.dp) {}; Menu("", "Políticas de privacidad", 0.dp) {}
    }
}

@Composable
// Muestra la confirmación de que terminó el flujo de la pantalla.
internal fun Success(title: String, text: String, actionLabel: String, action: () -> Unit) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(title, fontSize = 26.sp); Spacer(Modifier.height(20.dp)); Box(Modifier.size(101.dp).clip(RoundedCornerShape(11.dp)).background(Color.Black), contentAlignment = Alignment.Center) { Text("✓", Modifier.padding(bottom = 13.dp), color = Color.White, fontSize = 85.sp) }
        Spacer(Modifier.height(23.dp)); Text(text, color = Color(0xFF6C6C6C), fontSize = 13.sp, lineHeight = 24.sp, textAlign = TextAlign.Center); Spacer(Modifier.height(18.dp)); BlackButton(actionLabel, Modifier.width(214.dp), action = action)
    }
}

@Composable
// Abre y selecciona el flujo inicial de las pantallas de la cuenta.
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
// Presenta una opción de ayuda junto con su icono.
internal fun HelpLine(icon: String, title: String, detail: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 34.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(icon, Modifier.size(36.dp).clip(RoundedCornerShape(7.dp)).background(Color(0xFFE1E1E1)).padding(top = 4.dp), fontSize = 25.sp, textAlign = TextAlign.Center)
        Column(Modifier.padding(start = 10.dp)) { Text(title, fontSize = 16.sp); Text(detail, fontSize = 13.sp, fontStyle = FontStyle.Italic, lineHeight = 20.sp) }
    }; Divider(Modifier.padding(horizontal = 31.dp), color = Line)
}

@Composable
// Presenta un dato acompañado de su etiqueta en la ficha.
internal fun InfoPair(label: String, value: String) = Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(label, fontSize = 16.sp); Text(value, color = Color(0xFF656565), fontSize = 16.sp)
}
