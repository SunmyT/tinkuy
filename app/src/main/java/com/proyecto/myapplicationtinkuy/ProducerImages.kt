package com.proyecto.myapplicationtinkuy

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.proyecto.myapplicationtinkuy.data.remote.PublicProducer
import com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct
import com.proyecto.myapplicationtinkuy.ui.components.CloudPhoto

// Selecciona los productos activos cuyo propietario coincide con el UID del perfil.
internal fun publicProducerProducts(ownerId: String, products: List<CatalogProduct>): List<CatalogProduct> {
    if (ownerId.isBlank() || ownerId == "unassigned") return emptyList()
    return products.filter { it.isActive && it.ownerId == ownerId }
}

@Composable
// Muestra la foto pública del productor y usa una imagen predeterminada si falta.
internal fun ProducerPhoto(name: String, profile: PublicProducer?, modifier: Modifier) {
    CloudPhoto(profile?.photo, modifier) {
        Image(painterResource(R.drawable.productor_perfil), "Foto de $name", it, contentScale = ContentScale.Crop)
    }
}
