package com.proyecto.myapplicationtinkuy.ui.components

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import com.proyecto.myapplicationtinkuy.AppIcon
import com.proyecto.myapplicationtinkuy.TinkuyIcon
import com.proyecto.myapplicationtinkuy.ui.theme.AppBackground
import com.proyecto.myapplicationtinkuy.ui.theme.Muted
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.proyecto.myapplicationtinkuy.BuildConfig
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
// Descarga una imagen de Cloudinary o muestra el recurso predeterminado si no está disponible.
internal fun CloudPhoto(url: String?, modifier: Modifier, placeholder: @Composable (Modifier) -> Unit) {
    if (BuildConfig.FIREBASE_EMULATORS) {
        placeholder(modifier)
        return
    }
    val bitmap by produceState<ImageBitmap?>(null, url) {
        value = null
        val parsed = url?.let(Uri::parse)
        // Solo descarga fotos de Cloudinary por HTTPS. En los demás casos mantiene la imagen predeterminada.
        if (parsed?.scheme != "https" || parsed.host != "res.cloudinary.com") return@produceState
        value = withContext(Dispatchers.IO) {
            try {
                val connection = URL(url).openConnection() as HttpURLConnection
                try {
                    connection.instanceFollowRedirects = false
                    connection.connectTimeout = 6000
                    connection.readTimeout = 8000
                    if (connection.responseCode != 200 || connection.contentLengthLong !in 1..5_242_880) null
                    else connection.inputStream.use {
                        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 })
                            ?.asImageBitmap()
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (_: java.io.IOException) {
                null
            }
        }
    }
    val image = bitmap
    if (image == null) placeholder(modifier)
    else Image(image, contentDescription = null, modifier = modifier, contentScale = ContentScale.Crop)
}

@Composable
// Muestra la imagen predeterminada cuando no hay una foto disponible.
internal fun ProductPhotoPlaceholder(modifier: Modifier) {
    Box(modifier.background(AppBackground), contentAlignment = Alignment.Center) {
        TinkuyIcon(AppIcon.Photo, tint = Muted, contentDescription = "Sin foto del producto")
    }
}
