package com.proyecto.myapplicationtinkuy.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.proyecto.myapplicationtinkuy.data.repository.BuyerRepository
import com.proyecto.myapplicationtinkuy.model.buyer.BuyerProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal class ProfileViewModel(private val repository: BuyerRepository) : ViewModel() {
    private val _write = MutableStateFlow(ProfileWriteState())
    val write = _write.asStateFlow()
    private var operation: Job? = null

    fun observeProfile(uid: String) = repository.observeProfile(uid)

    fun save(uid: String, profile: BuyerProfile) {
        if (operation?.isActive == true) return
        operation = viewModelScope.launch {
            _write.value = ProfileWriteState(uid, saving = true)
            _write.value = try {
                repository.saveProfile(uid, profile)
                ProfileWriteState(uid)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                ProfileWriteState(uid, error = "No pudimos guardar tus datos.")
            }
        }
    }

    fun clear() {
        operation?.cancel()
        operation = null
        _write.value = ProfileWriteState()
    }
}

internal data class ProfileWriteState(
    val uid: String? = null,
    val saving: Boolean = false,
    val error: String? = null
)
