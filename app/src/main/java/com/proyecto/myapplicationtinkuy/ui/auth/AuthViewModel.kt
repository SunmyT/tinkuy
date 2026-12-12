package com.proyecto.myapplicationtinkuy.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.proyecto.myapplicationtinkuy.data.auth.AuthRepository
import com.proyecto.myapplicationtinkuy.data.auth.AuthUser
import com.proyecto.myapplicationtinkuy.data.repository.BuyerRepository
import com.proyecto.myapplicationtinkuy.model.buyer.BuyerProfile
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AuthUiState(
    val loading: Boolean = false,
    val error: String? = null,
    val info: String? = null,
    val resetSent: Boolean = false
)

@HiltViewModel
internal class AuthViewModel @Inject constructor(
    private val repo: AuthRepository,
    private val profiles: BuyerRepository
) : ViewModel() {

    private val _state = MutableStateFlow(AuthUiState())
    val state: StateFlow<AuthUiState> = _state.asStateFlow()

    private val _session = MutableStateFlow(repo.currentUser)
    val session: StateFlow<AuthUser?> = _session.asStateFlow()
    private var operation: Job? = null
    private var registration: Registration? = null
    private var registrationUid: String? = null

    init {
        viewModelScope.launch {
            repo.session.collect {
                val current = repo.currentUser
                val draftUid = registrationUid
                if (draftUid != null && draftUid != current?.uid) clearRegistration()
                _session.value = current
            }
        }
    }

    // Guarda los datos ingresados durante el registro para completar el perfil.
    fun saveRegistration(name: String, surname: String, email: String, phone: String) {
        registration = Registration(name.trim(), surname.trim(), email.trim(), phone.trim())
    }

    // Quita los avisos de autenticación que ya se mostraron.
    fun clearMessages() = _state.update { AuthUiState(loading = it.loading) }

    // Inicia sesión con el correo y la contraseña indicados.
    fun login(email: String, password: String) =
        launchAction { repo.login(email, password) }

    // Crea una cuenta con sus datos de registro y las credenciales indicadas.
    fun register(password: String) = launchAction {
        val draft = registration ?: return@launchAction Result.failure(
            IllegalStateException("Vuelve al formulario y completa tus datos.")
        )
        draft.toProfile().validationMessage()?.let {
            return@launchAction Result.failure(IllegalArgumentException(it))
        }
        val uid = repo.register(draft.names, draft.surnames, draft.email, password).getOrElse {
            return@launchAction Result.failure(it)
        }
        if (repo.currentUser?.uid != uid) {
            clearRegistration()
            return@launchAction Result.success(Unit)
        }
        registrationUid = uid
        persistRegistration()
        if (repo.currentUser?.uid == uid) repo.sendEmailVerification() else Result.success(Unit)
    }

    // Solicita a Firebase el correo para restablecer la contraseña.
    fun resetPassword(email: String) =
        launchAction(onSuccess = { _state.update { it.copy(resetSent = true) } }) {
            repo.sendPasswordReset(email)
        }

    // Solicita que se reenvíe el correo de verificación.
    fun resendVerification() = launchAction(
        onSuccess = {
            _state.update { it.copy(info = "Correo reenviado. Revisa también la carpeta de spam.") }
        }
    ) {
        val uid = repo.currentUser?.uid
        persistRegistration()
        if (uid != null && repo.currentUser?.uid == uid) repo.sendEmailVerification()
        else Result.success(Unit)
    }

    // Consulta si la cuenta ya completó la verificación del correo.
    fun checkVerified() = launchAction {
        val uid = repo.currentUser?.uid
        persistRegistration()
        if (uid != null && repo.currentUser?.uid == uid && !repo.isEmailVerified()) {
            _state.update {
                it.copy(info = "Aún no verificaste tu correo. Revisa tu conexión y vuelve a intentarlo después de abrir el enlace.")
            }
        }
        Result.success(Unit)
    }

    // Cierra la sesión y limpia el estado asociado a la cuenta.
    fun logout() {
        operation?.cancel()
        clearRegistration()
        repo.logout()
        _session.value = null
        _state.value = AuthUiState()
    }

    // Guarda en Room el perfil del registro si sigue activa la misma cuenta.
    private suspend fun persistRegistration() {
        val draft = registration ?: return
        val uid = registrationUid ?: return
        if (repo.currentUser?.uid != uid) return
        profiles.createProfile(uid, draft.toProfile())
        if (registrationUid == uid) clearRegistration()
    }

    // Descarta los datos temporales del registro terminado o cancelado.
    private fun clearRegistration() {
        registration = null
        registrationUid = null
    }

    // Ejecuta una acción de la pantalla y registra su progreso y resultado.
    private fun launchAction(
        onSuccess: () -> Unit = {},
        block: suspend () -> Result<Unit>
    ) {
        if (operation?.isActive == true) return
        operation = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null, info = null) }
            val result = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                Result.failure(IllegalStateException("No pudimos guardar tu perfil. Inténtalo de nuevo."))
            }
            _session.value = repo.currentUser
            result.fold(
                onSuccess = {
                    _state.update { s -> s.copy(loading = false) }
                    onSuccess()
                },
                onFailure = { e ->
                    _state.update { s -> s.copy(loading = false, error = e.message) }
                }
            )
        }
    }

    private data class Registration(val names: String, val surnames: String, val email: String, val phone: String) {
        // Convierte los datos anotados durante el registro en un perfil de comprador.
        fun toProfile() = BuyerProfile(
            name = "$names $surnames".trim(),
            phone = phone,
            names = names,
            surnames = surnames,
            email = email
        )
    }
}
