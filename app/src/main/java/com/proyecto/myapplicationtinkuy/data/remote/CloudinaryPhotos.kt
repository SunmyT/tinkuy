package com.proyecto.myapplicationtinkuy.data.remote

import android.content.Context
import android.net.Uri
import com.proyecto.myapplicationtinkuy.BuildConfig
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal object CloudinaryPhotos {
    enum class Destination(val preset: String) {
        PRODUCT(BuildConfig.CLOUDINARY_PRODUCTS_PRESET),
        PROFILE(BuildConfig.CLOUDINARY_PROFILES_PRESET)
    }

    // Comprueba que esté configurada la carga de imágenes para el destino indicado.
    fun configured(destination: Destination): Boolean =
        !BuildConfig.FIREBASE_EMULATORS && BuildConfig.CLOUDINARY_CLOUD.isNotBlank() && destination.preset.isNotBlank()

    // Carga una imagen válida a Cloudinary y comprueba la dirección de la imagen devuelta.
    suspend fun upload(context: Context, image: Uri, destination: Destination): String = withContext(Dispatchers.IO) {
        check(configured(destination)) { "La carga de imágenes todavía no está configurada." }
        val resolver = context.contentResolver
        val mime = resolver.getType(image)
        require(mime in setOf("image/jpeg", "image/png", "image/webp")) { "Selecciona una imagen JPEG, PNG o WebP." }
        val bytes = requireNotNull(resolver.openInputStream(image)).use { input ->
            val buffer = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(16_384)
            while (true) {
                val length = input.read(chunk)
                if (length == -1) break
                require(buffer.size() + length <= 5_000_000) { "La imagen supera los 5 MB." }
                buffer.write(chunk, 0, length)
            }
            buffer.toByteArray()
        }
        val boundary = UUID.randomUUID().toString()
        val connection = URL("https://api.cloudinary.com/v1_1/${BuildConfig.CLOUDINARY_CLOUD}/image/upload")
            .openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 25_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            connection.outputStream.use { output ->
                // Añade una sección del formulario que se envía al subir una imagen.
                fun part(text: String) = output.write(text.toByteArray(Charsets.UTF_8))
                part("--$boundary\r\nContent-Disposition: form-data; name=\"upload_preset\"\r\n\r\n")
                part("${destination.preset}\r\n")
                part("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"image\"\r\n")
                part("Content-Type: $mime\r\n\r\n")
                output.write(bytes)
                part("\r\n--$boundary--\r\n")
            }
            check(connection.responseCode in 200..299) { "Cloudinary no aceptó la imagen." }
            val result = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            result.getString("secure_url").also { url ->
                val parsed = Uri.parse(url)
                check(parsed.scheme == "https" && parsed.host == "res.cloudinary.com" &&
                    parsed.pathSegments.firstOrNull() == BuildConfig.CLOUDINARY_CLOUD)
            }
        } finally {
            connection.disconnect()
        }
    }
}
