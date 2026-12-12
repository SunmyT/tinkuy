package com.proyecto.myapplicationtinkuy.ui.cart

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.proyecto.myapplicationtinkuy.AppIcon
import com.proyecto.myapplicationtinkuy.Screen
import com.proyecto.myapplicationtinkuy.TinkuyIcon
import com.proyecto.myapplicationtinkuy.model.cart.CartSnapshot
import com.proyecto.myapplicationtinkuy.model.order.ShopOrderItem
import com.proyecto.myapplicationtinkuy.model.order.formatCents
import com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct
import com.proyecto.myapplicationtinkuy.ui.components.Header
import com.proyecto.myapplicationtinkuy.ui.components.ProductPhotoPlaceholder
import com.proyecto.myapplicationtinkuy.ui.components.Thumb
import com.proyecto.myapplicationtinkuy.ui.components.Page
import com.proyecto.myapplicationtinkuy.ui.theme.Ink
import com.proyecto.myapplicationtinkuy.ui.theme.Line
import com.proyecto.myapplicationtinkuy.ui.theme.Muted
import com.proyecto.myapplicationtinkuy.ui.theme.TinkuyGreen

@Composable
// Muestra el carrito, su total y la acción para confirmar la compra.
internal fun CartScreen(
    go: (Screen) -> Unit,
    snapshot: CartSnapshot,
    changeQuantity: (String, Int) -> Unit,
    isSaving: Boolean,
    error: String?,
    back: () -> Unit,
    onConfirm: () -> Unit
) = Page(Screen.Cart, go) {
    val confirmable = snapshot.checkoutProducts.isNotEmpty()
    Column(Modifier.fillMaxSize()) {
        Header("Mi carrito", back = back)
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("${snapshot.items.size} productos · ${snapshot.items.sumOf { it.quantity }} unidades",
                color = Muted, style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { go(Screen.Catalog) }) { Text("Seguir comprando", color = TinkuyGreen) }
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            snapshot.items.forEach { item ->
                val pending = item.productId in snapshot.pendingProducts
                CartProductCard(
                    item = item,
                    product = snapshot.productDetails[item.productId],
                    stock = snapshot.available[item.productId] ?: 0,
                    enabled = !isSaving && !pending,
                    pending = pending,
                    rejection = snapshot.rejectionByProduct[item.productId],
                    decrease = { changeQuantity(item.productId, -1) },
                    increase = { changeQuantity(item.productId, 1) },
                    remove = { changeQuantity(item.productId, -item.quantity) }
                )
            }
        }
        val totalCents = snapshot.items.filter { it.productId in snapshot.checkoutProducts }
            .fold(0L) { sum, item -> Math.addExact(sum, Math.multiplyExact(item.quantity.toLong(), item.unitPriceCents)) }
        Surface(
            color = Color.White,
            shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
            border = BorderStroke(1.dp, Line)
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)) {
                if (snapshot.blockedProducerGroups > 0) {
                    Text(
                        if (snapshot.oversizedProducerGroups > 0) {
                            "Máximo ${com.proyecto.myapplicationtinkuy.model.order.MAX_CART_ORDER_LINES} productos distintos por productor en cada pedido. Los grupos que superan el máximo permanecerán en el carrito."
                        } else {
                            "Los grupos pendientes o con problemas de stock o precio permanecerán en el carrito."
                        },
                        color = Muted, style = MaterialTheme.typography.bodySmall
                    )
                }
                (error ?: snapshot.checkoutError)?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(if (snapshot.blockedProducerGroups > 0) "Total a confirmar" else "Total",
                        color = Ink, style = MaterialTheme.typography.titleMedium)
                    Text(formatCents(totalCents), color = TinkuyGreen,
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onConfirm,
                    enabled = !isSaving && confirmable,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = TinkuyGreen)
                ) { Text(if (isSaving) "Guardando…" else "Confirmar compra") }
                Spacer(Modifier.height(2.dp))
            }
        }
    }
}

@Composable
// Muestra el estado vacío del carrito y permite regresar al catálogo.
internal fun EmptyCartScreen(go: (Screen) -> Unit, back: () -> Unit) = Page(Screen.Cart, go) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Header("Mi carrito", back = back)
        Spacer(Modifier.weight(1f))
        Box(
            Modifier.size(92.dp).clip(CircleShape).background(Color(0xFFE8F2EC)),
            contentAlignment = Alignment.Center
        ) {
            TinkuyIcon(AppIcon.Cart, Modifier.size(44.dp), tint = TinkuyGreen,
                contentDescription = "Carrito vacío")
        }
        Text("Tu carrito está vacío", Modifier.padding(top = 16.dp), color = Ink,
            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text("Explora el catálogo y descubre productos artesanales", Modifier.padding(horizontal = 32.dp, vertical = 8.dp),
            color = Muted, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        Button(onClick = { go(Screen.Catalog) }, modifier = Modifier.padding(top = 12.dp).heightIn(min = 50.dp),
            shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = TinkuyGreen)) {
            Text("Explorar catálogo")
        }
        androidx.compose.material3.TextButton(onClick = { go(Screen.Orders) }) { Text("Ver mis pedidos") }
        Spacer(Modifier.weight(1f))
    }
}

@Composable
// Muestra una línea del carrito con su foto, importe y controles de cantidad.
private fun CartProductCard(
    item: ShopOrderItem,
    product: CatalogProduct?,
    stock: Int,
    enabled: Boolean,
    pending: Boolean,
    rejection: String?,
    decrease: () -> Unit,
    increase: () -> Unit,
    remove: () -> Unit
) {
    val productTitle = product?.name ?: item.productName.takeIf { it != item.productId } ?: "Producto no disponible"
    Surface(Modifier.fillMaxWidth().padding(horizontal = 15.dp), color = Color.White,
        shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, Line)) {
        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val photo = Modifier.size(78.dp).clip(RoundedCornerShape(12.dp))
                if (product != null && product.imagePath.isNotBlank()) Thumb(product, photo)
                else ProductPhotoPlaceholder(photo)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(productTitle, color = Ink, style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold)
                    Text(product?.producer?.takeIf(String::isNotBlank) ?: "Productor no disponible",
                        color = Muted, style = MaterialTheme.typography.bodySmall)
                    val unit = product?.unit.orEmpty()
                    val price = if (item.unitPriceCents > 0) formatCents(item.unitPriceCents) +
                        if (unit.isBlank()) "" else " por $unit" else "Precio no disponible"
                    Text(price, color = TinkuyGreen,
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text("Stock disponible: $stock", color = Muted, style = MaterialTheme.typography.bodySmall)
                    when {
                        pending -> Text("Compra pendiente de confirmación del servidor", color = Muted,
                            style = MaterialTheme.typography.bodySmall)
                        item.quantity > stock -> Text("Stock insuficiente para confirmar", color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall)
                        rejection != null -> Text("Compra rechazada. $rejection Ajusta la línea para reintentar.",
                            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
                IconButton(onClick = remove, enabled = enabled,
                    modifier = Modifier.size(42.dp).semantics { contentDescription = "Eliminar $productTitle del carrito" }) {
                    TinkuyIcon(AppIcon.Delete, tint = if (enabled) MaterialTheme.colorScheme.error else Muted)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    QuantityButton("−", enabled && item.quantity > 0, "Disminuir cantidad", decrease)
                    Text(item.quantity.toString(), Modifier.padding(horizontal = 13.dp), color = Ink,
                        fontWeight = FontWeight.SemiBold)
                    QuantityButton("+", enabled && item.quantity < stock, "Aumentar cantidad", increase)
                }
                val subtotal = Math.multiplyExact(item.quantity.toLong(), item.unitPriceCents)
                Text(if (subtotal > 0) "Subtotal " + formatCents(subtotal) else "Subtotal no disponible", color = Ink,
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
// Muestra un botón para aumentar o reducir la cantidad de un producto.
private fun QuantityButton(label: String, enabled: Boolean, description: String, action: () -> Unit) {
    Button(onClick = action, enabled = enabled, modifier = Modifier.size(38.dp),
        shape = CircleShape, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE8F2EC), contentColor = TinkuyGreen)) {
        Text(label, Modifier.semantics { contentDescription = description }, fontSize = 19.sp,
            fontWeight = FontWeight.SemiBold)
    }
}
