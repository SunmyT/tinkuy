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
    private fun document(uid: String) = firestore.collection("users").document(uid)

    suspend fun fetch(uid: String): BuyerProfileEntity? {
        check(auth.currentUser?.uid == uid)
        return document(uid).get(Source.SERVER).await().toProfile(uid)
    }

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

    // Keep the repository lock until Firestore completes the in-flight transaction.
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

    private fun DocumentSnapshot.toProfile(uid: String): BuyerProfileEntity? =
        data?.let { UserProfileDocument.decode(uid, it) }
}
