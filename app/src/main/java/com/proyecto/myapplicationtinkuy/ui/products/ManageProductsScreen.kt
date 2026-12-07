package com.proyecto.myapplicationtinkuy.ui.products

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.proyecto.myapplicationtinkuy.Screen
import com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct
import com.proyecto.myapplicationtinkuy.model.catalog.ProductDraft
import com.proyecto.myapplicationtinkuy.ui.components.Header
import com.proyecto.myapplicationtinkuy.ui.components.Page

@Composable
internal fun ManageProductsScreen(
    uid: String,
    name: String,
    products: List<CatalogProduct>,
    categories: List<com.proyecto.myapplicationtinkuy.model.catalog.CatalogCategory>,
    error: String?,
    go: (Screen) -> Unit,
    back: () -> Unit,
    save: (ProductDraft, String?, () -> Unit) -> Unit,
    deactivate: (String) -> Unit
) = Page(Screen.ManageProducts, go) {
    var editing by rememberSaveable(uid) { mutableStateOf<String?>(null) }
    val selected = products.firstOrNull { it.id == editing }
    Column {
        Header("Mis productos", back = back)
        TextButton(onClick = { editing = "" }) { Text("Nuevo producto") }
        if (editing == null) error?.let { Text(it, Modifier.padding(horizontal = 16.dp)) }
        LazyColumn(Modifier.padding(horizontal = 16.dp)) {
            items(products, key = { it.id }) { product ->
                Row {
                    Text(product.name, modifier = Modifier.weight(1f).padding(vertical = 12.dp))
                    TextButton(onClick = { editing = product.id }) { Text("Editar") }
                    if (product.isActive) {
                        TextButton(onClick = { deactivate(product.id) }) { Text("Desactivar") }
                    }
                }
                product.lastSyncError?.let { Text(it) }
                if (product.lastSyncError == null && product.syncStatus != "SYNCED") Text("Sincronización pendiente")
            }
        }
    }
    if (editing != null) {
        var title by rememberSaveable(editing) { mutableStateOf(selected?.name.orEmpty()) }
        var description by rememberSaveable(editing) { mutableStateOf(selected?.description.orEmpty()) }
        var price by rememberSaveable(editing) { mutableStateOf(selected?.priceCents?.toString().orEmpty()) }
        var stock by rememberSaveable(editing) { mutableStateOf(selected?.stock?.toString().orEmpty()) }
        var unit by rememberSaveable(editing) { mutableStateOf(selected?.unit.orEmpty()) }
        var image by rememberSaveable(editing) { mutableStateOf(selected?.imagePath.orEmpty()) }
        var categoryId by rememberSaveable(editing) { mutableStateOf(selected?.categoryId) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (selected == null) "Nuevo producto" else "Editar producto") },
            text = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("Nombre") })
                    OutlinedTextField(description, { description = it }, label = { Text("Descripción") })
                    OutlinedTextField(price, { price = it }, label = { Text("Precio en céntimos") })
                    OutlinedTextField(stock, { stock = it }, label = { Text("Stock inicial") }, enabled = selected == null)
                    OutlinedTextField(unit, { unit = it }, label = { Text("Unidad") })
                    com.proyecto.myapplicationtinkuy.ui.components.CloudPhoto(image, Modifier.fillMaxWidth()) {}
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
                    enabled = price.toLongOrNull() != null && stock.toIntOrNull() != null &&
                        (categoryId != null || selected != null),
                    onClick = {
                        val draft = ProductDraft(uid, categoryId, title, description,
                            price.toLong(), stock.toInt(), unit, image,
                            selected?.producer ?: name, selected?.region.orEmpty())
                        save(draft, selected?.id) { editing = null }
                    }
                ) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancelar") } }
        )
    }
}
