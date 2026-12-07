package com.proyecto.myapplicationtinkuy.data.auth

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.UserProfileChangeRequest
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class FirebaseAuthRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) : AuthRepository {

    override val currentUser: AuthUser?
        get() = auth.currentUser?.let { AuthUser(it.uid, it.displayName, it.email, it.isEmailVerified) }

    override val session = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { trySend(currentUser) }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    override suspend fun login(email: String, password: String) = safe {
        auth.signInWithEmailAndPassword(email, password).await()
        Unit
    }

    override suspend fun register(
        name: String, surname: String, email: String, password: String
    ) = safe {
        val user = checkNotNull(auth.createUserWithEmailAndPassword(email, password).await().user)
        try {
            user.updateProfile(
                UserProfileChangeRequest.Builder()
                    .setDisplayName("$name $surname".trim())
                    .build()
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // El perfil de Room conserva los datos del registro.
        }
        user.uid
    }

    override suspend fun sendPasswordReset(email: String) = safe {
        auth.sendPasswordResetEmail(email).await()
        Unit
    }

    override suspend fun sendEmailVerification() = safe {
        checkNotNull(auth.currentUser).sendEmailVerification().await()
        Unit
    }

    override suspend fun isEmailVerified(): Boolean = try {
        val user = checkNotNull(auth.currentUser)
        user.reload().await()
        auth.currentUser?.takeIf { it.uid == user.uid }?.isEmailVerified == true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

    override fun logout() = auth.signOut()

    private suspend fun <T> safe(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(Exception(messageFor(e)))
    }

    private fun messageFor(e: Exception): String = when (e) {
        is FirebaseNetworkException -> "Sin conexión. Revisa tu internet."
        is FirebaseAuthUserCollisionException -> "Este correo ya está registrado."
        is FirebaseAuthWeakPasswordException -> "La contraseña es muy débil."
        is FirebaseAuthInvalidUserException,
        is FirebaseAuthInvalidCredentialsException -> "Correo o contraseña incorrectos."
        else -> "No se pudo completar la operación. Inténtalo de nuevo."
    }
}
