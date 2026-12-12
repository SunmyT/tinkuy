package com.proyecto.myapplicationtinkuy.ui.screens

import com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.proyecto.myapplicationtinkuy.Screen
import com.proyecto.myapplicationtinkuy.TinkuyIcon
import com.proyecto.myapplicationtinkuy.AppIcon
import com.proyecto.myapplicationtinkuy.ui.components.Grid
import com.proyecto.myapplicationtinkuy.ui.components.Page
import com.proyecto.myapplicationtinkuy.ui.theme.Ink
import com.proyecto.myapplicationtinkuy.ui.theme.Muted
import com.proyecto.myapplicationtinkuy.ProducerPhoto
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip

@Composable
// Muestra el perfil público, su catálogo y las opiniones sobre la atención.
internal fun ProducerScreen(
    producerId: String,
    product: CatalogProduct?,
    producerProfile: com.proyecto.myapplicationtinkuy.data.remote.PublicProducer?,
    go: (Screen) -> Unit,
    openProduct: (CatalogProduct) -> Unit,
    products: List<CatalogProduct>,
    back: () -> Unit,
    reviews: com.proyecto.myapplicationtinkuy.data.remote.OrderReviewsRemote? = null
) {
    val name = producerProfile?.name.orEmpty().ifBlank { product?.producer.orEmpty().ifBlank { "Productor" } }
    Page(Screen.Producer, go) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = 36.dp)
        ) {
            IconButton(
                onClick = back,
                modifier = Modifier.padding(horizontal = 18.dp)
            ) {
                TinkuyIcon(
                    AppIcon.Back,
                    tint = Ink,
                    contentDescription = "Volver"
                )
            }

            Spacer(Modifier.height(3.dp))

            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                ProducerPhoto(name, producerProfile, Modifier.size(100.dp).clip(CircleShape))

                Text(name, fontSize = 23.sp)
                producerProfile?.district?.let { Text(it, fontSize = 11.sp, color = Muted) }

                Spacer(Modifier.height(17.dp))

            }

            Spacer(Modifier.height(19.dp))

            Text("Productos", Modifier.padding(horizontal = 18.dp), fontSize = 16.sp)

            val published = com.proyecto.myapplicationtinkuy.publicProducerProducts(producerId, products)
            if (published.isEmpty()) {
                Text("Este productor aún no tiene productos publicados.", Modifier.padding(18.dp), color = Muted)
            } else {
                Grid(published, openProduct, Modifier.padding(18.dp))
            }
            if (reviews != null) {
                com.proyecto.myapplicationtinkuy.ui.components.PublicReviews(
                    reviews, com.proyecto.myapplicationtinkuy.data.remote.ReviewTarget(producerId),
                    Modifier.padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 24.dp)
                )
            }
        }
    }
}
