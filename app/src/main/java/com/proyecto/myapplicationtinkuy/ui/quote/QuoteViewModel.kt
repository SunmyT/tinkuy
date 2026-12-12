package com.proyecto.myapplicationtinkuy.ui.quote

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct
import com.proyecto.myapplicationtinkuy.data.repository.QuoteRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class QuoteWriteState(val saving: Boolean = false, val error: String? = null)

internal class QuoteViewModel(private val uid: String?, private val quotes: QuoteRepository) : ViewModel() {
    private val write = MutableStateFlow(QuoteWriteState())
    val state = write.asStateFlow()

    // Guarda la cotización del producto y avisa a la pantalla cuando termina.
    fun save(id: String, product: CatalogProduct, quantity: Int, details: String, saved: (String) -> Unit) {
        if (write.value.saving) return
        val buyer = uid ?: run {
            write.value = QuoteWriteState(error = "Inicia sesión para guardar tu solicitud.")
            return
        }
        write.value = QuoteWriteState(saving = true)
        viewModelScope.launch {
            try {
                quotes.save(buyer, id, product.id, quantity, details)
                write.value = QuoteWriteState()
                saved(id)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                write.value = QuoteWriteState(error = "No pudimos guardar la solicitud.")
            }
        }
    }
}
