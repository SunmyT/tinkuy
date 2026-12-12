package com.proyecto.myapplicationtinkuy.ui.screens

import com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.proyecto.myapplicationtinkuy.AppIcon
import com.proyecto.myapplicationtinkuy.Screen
import com.proyecto.myapplicationtinkuy.TinkuyIcon
import com.proyecto.myapplicationtinkuy.ui.components.BlackButton
import com.proyecto.myapplicationtinkuy.ui.components.Grid
import com.proyecto.myapplicationtinkuy.ui.components.Header
import com.proyecto.myapplicationtinkuy.ui.components.Page
import com.proyecto.myapplicationtinkuy.ui.theme.Muted
import com.proyecto.myapplicationtinkuy.ui.theme.TinkuyGreen

@Composable
// Muestra los productos activos que la cuenta guardó como favoritos.
internal fun FavoritesScreen(
    go: (Screen) -> Unit,
    back: () -> Unit,
    products: List<CatalogProduct>,
    openProduct: (CatalogProduct) -> Unit,
    loadMessage: String? = null
) = Page(Screen.Favorites, go) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Header("Favoritos", back = back)
        when {
            loadMessage != null -> Text(loadMessage, Modifier.padding(24.dp), color = Muted)
            products.isEmpty() -> Column(
                Modifier.fillMaxSize().padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                TinkuyIcon(AppIcon.Heart, Modifier.size(40.dp), TinkuyGreen)
                Text(
                    "Aún no tienes productos favoritos. Toca el corazón en un producto para guardarlo aquí.",
                    color = Muted,
                    textAlign = TextAlign.Center
                )
                BlackButton("Explorar catálogo") { go(Screen.Catalog) }
            }
            else -> Grid(products, openProduct, Modifier.padding(20.dp))
        }
    }
}
