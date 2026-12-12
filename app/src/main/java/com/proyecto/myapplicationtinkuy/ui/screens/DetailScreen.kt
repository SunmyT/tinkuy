
package com.proyecto.myapplicationtinkuy.ui.screens

import com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.proyecto.myapplicationtinkuy.AppIcon
import com.proyecto.myapplicationtinkuy.ProducerPhoto
import com.proyecto.myapplicationtinkuy.ui.components.BlackButton
import com.proyecto.myapplicationtinkuy.Screen
import com.proyecto.myapplicationtinkuy.TinkuyIcon
import com.proyecto.myapplicationtinkuy.ui.components.Page
import com.proyecto.myapplicationtinkuy.ui.components.Thumb
import com.proyecto.myapplicationtinkuy.ui.theme.AppBackground
import com.proyecto.myapplicationtinkuy.ui.theme.Ink
import com.proyecto.myapplicationtinkuy.ui.theme.Muted
import com.proyecto.myapplicationtinkuy.ui.theme.TinkuyGreen

@Composable
// Muestra la información del producto, su productor y las acciones disponibles.
internal fun DetailScreen(
    product: CatalogProduct,
    producerProfile: com.proyecto.myapplicationtinkuy.data.remote.PublicProducer?,
    reviews: com.proyecto.myapplicationtinkuy.data.remote.OrderReviewsRemote?,
    canTrade: Boolean,
    canAdd: Boolean,
    go: (Screen) -> Unit,
    openProducer: () -> Unit,
    back: () -> Unit,
    isFavorite: Boolean,
    canToggleFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    cartBusy: Boolean,
    actionError: String?,
    add: () -> Unit
) = Page(Screen.Detail, go) {

    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 82.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(352.dp)
            ) {
                Thumb(
                    product,
                    Modifier.matchParentSize()
                )

                IconButton(
                    onClick = back,
                    modifier = Modifier
                        .padding(12.dp)
                        .background(Color.White, CircleShape)
                        .semantics {
                            contentDescription = "Volver"
                        }
                ) {
                    TinkuyIcon(
                        AppIcon.Back,
                        tint = Ink
                    )
                }

                if (!com.proyecto.myapplicationtinkuy.LocalProducerMode.current) IconButton(
                    onClick = onToggleFavorite,
                    enabled = canToggleFavorite,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .background(if (isFavorite) TinkuyGreen else Color.White, CircleShape)
                        .semantics {
                            contentDescription = if (isFavorite) "Quitar de favoritos" else "Guardar en favoritos"
                        }
                ) {
                    TinkuyIcon(
                        AppIcon.Heart,
                        tint = if (isFavorite) Color.White else TinkuyGreen
                    )
                }

                Text(
                    text = "Foto referencial",
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp)
                        .background(
                            Color.White,
                            RoundedCornerShape(12.dp)
                        )
                        .padding(
                            horizontal = 8.dp,
                            vertical = 4.dp
                        ),
                    fontSize = 11.sp,
                    color = Ink
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(
                        RoundedCornerShape(
                            topStart = 19.dp,
                            topEnd = 19.dp
                        )
                    )
                    .background(Color.White)
                    .padding(
                        horizontal = 20.dp,
                        vertical = 20.dp
                    )
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = product.name,
                        modifier = Modifier.weight(1f),
                        fontSize = 19.sp,
                        color = Ink,
                        fontWeight = FontWeight.Medium
                    )

                }

                Spacer(Modifier.height(4.dp))

                Row(
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        text = com.proyecto.myapplicationtinkuy.model.order.formatCents(product.priceCents),
                        fontSize = 21.sp,
                        color = Ink,
                        fontWeight = FontWeight.Medium
                    )

                    if (product.unit.isNotBlank()) Text(
                        text = " por " + product.unit,
                        modifier = Modifier.padding(bottom = 3.dp),
                        fontSize = 10.sp,
                        color = Muted
                    )
                }

                Spacer(Modifier.height(15.dp))

                Text(
                    text = "Disponible: ${product.stock}",
                    fontSize = 11.sp,
                    color = Ink
                )

                Spacer(Modifier.height(7.dp))

                Text(
                    text = product.description,
                    fontSize = 11.sp,
                    color = Muted
                )

                Spacer(Modifier.height(16.dp))

                val producerName = producerProfile?.name.orEmpty().ifBlank { product.producer.ifBlank { "Productor" } }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(AppBackground)
                        .clickable(enabled = product.hasIdentifiedOwner, onClick = openProducer)
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ProducerPhoto(producerName, producerProfile, Modifier.size(42.dp).clip(CircleShape))

                    Column(
                        modifier = Modifier
                            .padding(start = 10.dp)
                            .weight(1f)
                    ) {
                        Text(
                            text = "Producido por",
                            fontSize = 9.sp,
                            color = Muted
                        )

                        Spacer(Modifier.height(3.dp))

                        Text(
                            text = producerName,
                            fontSize = 12.sp,
                            color = Ink,
                            fontWeight = FontWeight.Medium
                        )

                        producerProfile?.district?.let { Text(it, fontSize = 10.sp, color = Muted) }
                    }
                }

                Spacer(Modifier.height(20.dp))
                if (reviews != null && product.hasIdentifiedOwner) {
                    com.proyecto.myapplicationtinkuy.ui.components.PublicReviews(
                        reviews, com.proyecto.myapplicationtinkuy.data.remote.ReviewTarget(product.id, 0)
                    )
                }


                if (actionError != null) {
                    Text(actionError, color = androidx.compose.material3.MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(16.dp))
            }
        }

        if (!com.proyecto.myapplicationtinkuy.LocalProducerMode.current) Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.White)
                .padding(
                    horizontal = 20.dp,
                    vertical = 12.dp
                ),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!canTrade) {
                Text(
                    "Este producto no está disponible para comprar desde esta cuenta.",
                    color = Muted, fontSize = 12.sp
                )
            } else {
            BlackButton(
                label = "Cotizar",
                modifier = Modifier.weight(1f),
                enabled = canTrade
            ) {
                go(Screen.Quote)
            }

            BlackButton(
                label = if (cartBusy) "Guardando…" else "Agregar",
                modifier = Modifier.weight(1f),
                enabled = canTrade && canAdd && !cartBusy,
                action = add
            )
            }
        }
    }
}
