package com.proyecto.myapplicationtinkuy.ui.products

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.draw.clip
import androidx.compose.material3.MaterialTheme
import com.proyecto.myapplicationtinkuy.ui.components.CommerceCard
import com.proyecto.myapplicationtinkuy.ui.components.Thumb
import com.proyecto.myapplicationtinkuy.ui.components.ProductPhotoPlaceholder
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.proyecto.myapplicationtinkuy.Screen
import com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct
import com.proyecto.myapplicationtinkuy.model.catalog.ProductDraft
import com.proyecto.myapplicationtinkuy.model.order.formatCents
import com.proyecto.myapplicationtinkuy.model.order.formatSolesInput
import com.proyecto.myapplicationtinkuy.model.order.parseSolesToCents
import com.proyecto.myapplicationtinkuy.ui.components.Header
import com.proyecto.myapplicationtinkuy.ui.components.Page
import java.util.UUID

@Composable
// Muestra los productos propios y permite crearlos, editarlos o cambiar su visibilidad.
internal fun ManageProductsScreen(
    uid: String,
    products: List<CatalogProduct>,
    categories: List<com.proyecto.myapplicationtinkuy.model.catalog.CatalogCategory>,
    error: String?,
    go: (Screen) -> Unit,
    back: () -> Unit,
    save: (ProductDraft, String?, () -> Unit) -> Unit,
    setActive: (String, Boolean) -> Unit,
    canReplenish: Boolean,
    replenishing: Boolean,
    clearError: () -> Unit,
    replenish: (String, String, Int, () -> Unit) -> Unit
) = Page(Screen.ManageProducts, go) {
    var editing by rememberSaveable(uid) { mutableStateOf<String?>(null) }
    var restockProduct by rememberSaveable(uid) { mutableStateOf<String?>(null) }
    var restockOperation by rememberSaveable(uid) { mutableStateOf<String?>(null) }
    var restockQuantity by rememberSaveable(uid) { mutableStateOf("") }
    val selected = products.firstOrNull { it.id == editing }
    Column {
        Header("Mis productos", back = back)
        TextButton(onClick = { editing = "" }) { Text("Nuevo producto") }
        if (editing == null) error?.let { Text(it, Modifier.padding(horizontal = 16.dp)) }
        LazyColumn(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(products, key = { it.id }) { product ->
                CommerceCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Thumb(product, Modifier.size(76.dp).clip(RoundedCornerShape(12.dp)))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(product.name.ifBlank { "Producto sin nombre" }, style = MaterialTheme.typography.titleMedium)
                            val categoryName = categories.find { it.id == product.categoryId }?.name
                            Text(categoryName?.takeIf { it.isNotBlank() } ?: "Sin categoría")
                            Text(if (product.priceCents > 0) formatCents(product.priceCents) else "Precio sin indicar")
                            val stock = product.stock.takeIf { it >= 0 }?.toString()
                            val unit = product.unit.takeIf { it.isNotBlank() }
                            Text(if (stock == null) "Stock sin indicar" else "Stock disponible: $stock")
                            Text(unit ?: "Unidad sin indicar")
                            Text(if (product.isActive) "Activo" else "Inactivo")
                        }
                    }
                    Column {
                        TextButton(onClick = { editing = product.id }) { Text("Editar") }
                        if (canReplenish && product.syncStatus == "SYNCED") {
                            TextButton(onClick = {
                                clearError()
                                restockProduct = product.id
                                restockQuantity = ""
                            }) { Text("Reponer stock") }
                        }
                        TextButton(onClick = { setActive(product.id, !product.isActive) }) {
                            Text(if (product.isActive) "Desactivar" else "Reactivar")
                        }
                    }
                    product.lastSyncError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (product.lastSyncError == null && product.syncStatus != "SYNCED") Text("Sincronización pendiente")
                }
            }
        }
    }
    restockProduct?.let { productId ->
        AlertDialog(
            onDismissRequest = { if (restockOperation == null) restockProduct = null },
            title = { Text("Reponer stock") },
            text = {
                Column {
                    OutlinedTextField(restockQuantity, { restockQuantity = it },
                        label = { Text("Unidades a añadir") }, enabled = restockOperation == null)
                    error?.let { Text(it) }
                }
            },
            confirmButton = {
                TextButton(enabled = !replenishing && (restockQuantity.toIntOrNull() ?: 0) > 0, onClick = {
                    val operation = restockOperation ?: UUID.randomUUID().toString()
                    restockOperation = operation
                    replenish(productId, operation, restockQuantity.toInt()) {
                        restockOperation = null
                        restockProduct = null
                    }
                }) { Text(if (restockOperation == null) "Añadir" else "Reintentar") }
            },
            dismissButton = {
                if (!replenishing) TextButton(onClick = {
                    restockOperation = null
                    restockProduct = null
                }) { Text(if (restockOperation == null) "Cancelar" else "Cerrar") }
            }
        )
    }
    if (editing == "" || selected != null) {
        var title by rememberSaveable(editing) { mutableStateOf(selected?.name.orEmpty()) }
        var description by rememberSaveable(editing) { mutableStateOf(selected?.description.orEmpty()) }
        // Usa una clave distinta porque los borradores anteriores guardaban el precio en céntimos.
        var price by key("product-price-in-soles") {
            rememberSaveable(editing) { mutableStateOf(selected?.priceCents?.let(::formatSolesInput).orEmpty()) }
        }
        var stock by rememberSaveable(editing) { mutableStateOf(selected?.stock?.toString().orEmpty()) }
        var unit by rememberSaveable(editing) { mutableStateOf(selected?.unit.orEmpty()) }
        var image by rememberSaveable(editing) { mutableStateOf(selected?.imagePath.orEmpty()) }
        var categoryId by rememberSaveable(editing) { mutableStateOf(selected?.categoryId) }
        val priceCents = parseSolesToCents(price)
        val stockUnits = stock.toIntOrNull()
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (selected == null) "Nuevo producto" else "Editar producto") },
            text = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("Nombre") })
                    OutlinedTextField(description, { description = it }, label = { Text("Descripción") })
                    OutlinedTextField(
                        price, { price = it }, label = { Text("Precio en soles") },
                        prefix = { Text("S/") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true, isError = price.isNotBlank() && priceCents == null
                    )
                    if (selected == null) {
                        OutlinedTextField(stock, { stock = it }, label = { Text("Stock inicial") })
                    }
                    OutlinedTextField(unit, { unit = it }, label = { Text("Unidad") })
                    com.proyecto.myapplicationtinkuy.ui.components.CloudPhoto(
                        image, Modifier.fillMaxWidth().height(112.dp).clip(RoundedCornerShape(12.dp)),
                        ::ProductPhotoPlaceholder
                    )
                    com.proyecto.myapplicationtinkuy.ui.components.PhotoPickerButton(
                        com.proyecto.myapplicationtinkuy.data.remote.CloudinaryPhotos.Destination.PRODUCT, { image = it }
                    )
                    categories.filter { it.isActive }.forEach { category ->
                        TextButton(onClick = { categoryId = category.id }) {
                            Text(if (categoryId == category.id) "✓ ${category.name}" else category.name)
                        }
                    }
                    error?.let { Text(it) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = priceCents != null && stockUnits != null &&
                        (categoryId != null || selected != null),
                    onClick = {
                        val draft = ProductDraft(uid, categoryId, title, description,
                            priceCents ?: return@TextButton, stockUnits ?: return@TextButton, unit, image)
                        save(draft, selected?.id) { editing = null }
                    }
                ) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancelar") } }
        )
    }
}
