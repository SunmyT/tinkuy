package com.proyecto.myapplicationtinkuy.data.remote

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.proyecto.myapplicationtinkuy.data.local.entity.BuyerProfileEntity
import javax.inject.Inject
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

internal data class PublicProducer(
    val name: String,
    val photo: String?,
    val district: String?,
    val province: String?,
    val department: String?
) {
    val location: String
        get() = listOfNotNull(district, province, department).distinct().joinToString(", ")
}

internal class PublicProducersRemote @Inject constructor(private val firestore: FirebaseFirestore) {
    // Ubica el documento del perfil público usando el UID del productor.
    private fun document(uid: String) = firestore.collection("publicProducers").document(uid)

    // Escucha los perfiles públicos de los productores identificados por sus UID.
    fun observe(uids: Set<String>): Flow<Map<String, PublicProducer>> = callbackFlow {
        val profiles = mutableMapOf<String, PublicProducer>()
        val subscriptions = uids.map { uid ->
            document(uid).addSnapshotListener { snapshot, error ->
                if (error != null) return@addSnapshotListener
                val name = snapshot?.getString("name")
                if (snapshot != null && name != null) {
                    // Obtiene un campo de ubicación pública y descarta los valores vacíos.
                    fun locality(key: String) = snapshot.getString(key)?.trim()?.takeIf { it.isNotEmpty() }
                    profiles[uid] = PublicProducer(
                        name, snapshot.getString("photo"),
                        locality("district"), locality("province"), locality("department")
                    )
                } else {
                    profiles.remove(uid)
                }
                trySend(profiles.toMap())
            }
        }
        awaitClose { subscriptions.forEach { it.remove() } }
    }

    // Publica el nombre, la foto y la ubicación visible del productor sin copiar el resto de su perfil.
    suspend fun publish(profile: BuyerProfileEntity, name: String, productId: String) {
        val reference = document(profile.ownerId)
        val previous = reference.get(Source.SERVER).await().data
        val keys = listOf("district", "province", "department")
        val registered = UserProfileDocument.locationFields(profile)
        val locality = keys.mapNotNull { key ->
            val value = registered[key] ?: (previous?.get(key) as? String)?.takeIf { it.isNotBlank() }
            value?.let { key to it }
        }.toMap()
        val location = locality.values.distinct().joinToString(", ")
        val publicFields = mapOf(
            "productId" to productId,
            "name" to name.trim(),
            "photo" to profile.photoPath.orEmpty().takeIf { it.startsWith("https://res.cloudinary.com/") }.orEmpty(),
            "location" to location.ifBlank { (previous?.get("location") as? String).orEmpty() }
        ) + locality
        if (previous != publicFields) reference.set(publicFields).await()
    }
}
