package com.proyecto.myapplicationtinkuy.data.remote

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.proyecto.myapplicationtinkuy.data.auth.AuthRepository
import com.proyecto.myapplicationtinkuy.data.local.entity.BuyerProfileEntity
import javax.inject.Inject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

internal class UserProfileRemoteDataSource @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: AuthRepository
) {
    // Ubica el documento del perfil público usando el UID del productor.
    private fun document(uid: String) = firestore.collection("users").document(uid)

    // Lee en Firestore el perfil privado indicado mediante su UID.
    suspend fun fetch(uid: String): BuyerProfileEntity? {
        check(auth.currentUser?.uid == uid)
        return document(uid).get(Source.SERVER).await().toProfile(uid)
    }

    // Escucha las actualizaciones del perfil privado de la cuenta indicada.
    fun observe(uid: String) = callbackFlow {
        val subscription = document(uid).addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            if (error != null) close(error)
            if (snapshot != null && !snapshot.metadata.isFromCache &&
                !snapshot.metadata.hasPendingWrites() && auth.currentUser?.uid == uid
            ) {
                try {
                    snapshot.toProfile(uid)?.let { trySend(it) }
                } catch (e: RuntimeException) {
                    close(e)
                }
            }
        }
        awaitClose { subscription.remove() }
    }

    // Conserva el bloqueo del repositorio hasta que Firestore responda a la escritura.
    // Actualiza en Firestore el perfil de la cuenta y conserva los datos históricos necesarios.
    suspend fun save(profile: BuyerProfileEntity) = withContext(NonCancellable) {
        val uid = profile.ownerId
        check(auth.currentUser?.uid == uid)
        val reference = document(uid)
        firestore.runTransaction { transaction ->
            val email = auth.currentUser?.takeIf { it.uid == uid }?.email
                ?: error("Sesión de perfil no disponible.")
            val previous = transaction.get(reference)
            check(auth.currentUser?.uid == uid)
            val fields = UserProfileDocument.writeFields(profile, email, previous.data, System.currentTimeMillis())
            transaction.set(reference, fields, SetOptions.merge())
            Unit
        }.await()
    }

    // Completa la ubicación remota con datos que ya estaban registrados localmente.
    suspend fun backfillLocation(profile: BuyerProfileEntity) = withContext(NonCancellable) {
        val uid = profile.ownerId
        check(auth.currentUser?.uid == uid)
        val reference = document(uid)
        firestore.runTransaction { transaction ->
            val current = transaction.get(reference).data ?: return@runTransaction
            check(auth.currentUser?.uid == uid && current["uid"] == uid)
            val missing = UserProfileDocument.locationFields(profile).filterKeys {
                (current[it] as? String).isNullOrBlank()
            }
            if (missing.isNotEmpty()) {
                transaction.update(reference, missing + ("updatedAt" to UserProfileDocument.updatedAt(current, System.currentTimeMillis())))
            }
        }.await()
    }

    // Convierte el documento privado de Firestore en el perfil de la cuenta.
    private fun DocumentSnapshot.toProfile(uid: String): BuyerProfileEntity? =
        data?.let { UserProfileDocument.decode(uid, it) }
}
