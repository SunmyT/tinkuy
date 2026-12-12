package com.proyecto.myapplicationtinkuy.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.proyecto.myapplicationtinkuy.data.remote.CloudinaryPhotos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
// Permite elegir una imagen del dispositivo y cargarla cuando está configurado Cloudinary.
internal fun PhotoPickerButton(
    destination: CloudinaryPhotos.Destination, onUploaded: (String) -> Unit, enabled: Boolean = true
) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var uploading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            uploading = true
            error = null
            try {
                onUploaded(CloudinaryPhotos.upload(context, uri, destination))
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalArgumentException) {
                error = e.message ?: "La imagen no es válida."
            } catch (_: Exception) {
                error = "No pudimos cargar la imagen."
            } finally {
                uploading = false
            }
        }
    }
    TextButton(
        onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        enabled = enabled && !uploading && CloudinaryPhotos.configured(destination)
    ) {
        if (destination == CloudinaryPhotos.Destination.PRODUCT) {
            com.proyecto.myapplicationtinkuy.TinkuyIcon(com.proyecto.myapplicationtinkuy.AppIcon.Photo)
        }
        Text(when {
            uploading -> "Cargando foto…"
            destination == CloudinaryPhotos.Destination.PRODUCT -> "Sube tu imagen"
            else -> "Elegir foto"
        })
    }
    if (!CloudinaryPhotos.configured(destination)) Text("La carga de fotos no está disponible en esta configuración.")
    error?.let { Text(it) }
}
