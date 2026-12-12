package com.proyecto.myapplicationtinkuy.data.auth

import kotlinx.coroutines.flow.Flow

data class AuthUser(val uid: String, val name: String?, val email: String?, val emailVerified: Boolean)

interface AuthRepository {
    val currentUser: AuthUser?
    val session: Flow<AuthUser?>
    // Inicia sesión con el correo y la contraseña indicados.
    suspend fun login(email: String, password: String): Result<Unit>
    // Crea una cuenta con sus datos de registro y las credenciales indicadas.
    suspend fun register(name: String, surname: String, email: String, password: String): Result<String>
    // Solicita a Firebase el correo para restablecer la contraseña.
    suspend fun sendPasswordReset(email: String): Result<Unit>
    // Envía el correo para verificar la dirección de la cuenta actual.
    suspend fun sendEmailVerification(): Result<Unit>
    // Consulta si la cuenta ya completó la verificación del correo.
    suspend fun isEmailVerified(): Boolean
    // Cierra la sesión y limpia el estado asociado a la cuenta.
    fun logout()
}
