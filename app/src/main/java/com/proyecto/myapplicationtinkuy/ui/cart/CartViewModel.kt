package com.proyecto.myapplicationtinkuy.ui.cart

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.proyecto.myapplicationtinkuy.data.repository.CartRepository
import com.proyecto.myapplicationtinkuy.model.cart.CartSnapshot
import com.proyecto.myapplicationtinkuy.model.order.ShopOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

internal data class CartUiState(
    val snapshot: CartSnapshot? = null,
    val saving: Boolean = false,
    val error: String? = null
)

internal class CartViewModel(private val uid: String?, private val cart: CartRepository) : ViewModel() {
    private val write = MutableStateFlow(CartUiState())
    private val snapshot: Flow<CartSnapshot?> = uid?.let(cart::observeByOwner)?.map { it } ?: emptyFlow()
    val state = combine(
        snapshot.onStart { emit(null) }.catch {
            write.value = CartUiState(error = "No pudimos cargar el carrito.")
            emit(null)
        }, write
    ) { current, operation -> operation.copy(snapshot = current) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CartUiState())

    // Aplica el cambio de cantidad a la línea del carrito y actualiza lo que ve la pantalla.
    fun change(product: String, delta: Int, saved: () -> Unit = {}) =
        perform("No pudimos actualizar el carrito.") { owner ->
            cart.changeQuantity(owner, product, delta)
            saved()
        }

    // Solicita la compra de los grupos válidos y conserva las líneas pendientes o rechazadas.
    fun checkout(id: String, saved: (ShopOrder) -> Unit) =
        perform("No pudimos guardar el pedido pendiente.") { owner ->
            saved(cart.checkout(owner, id))
        }

    // Ejecuta una escritura del carrito para la cuenta activa y muestra su error o resultado.
    private fun perform(message: String, operation: suspend (String) -> Unit) {
        if (write.value.saving) return
        val owner = uid ?: run {
            write.value = CartUiState(error = "Inicia sesión para modificar el carrito.")
            return
        }
        write.value = CartUiState(saving = true)
        viewModelScope.launch {
            try {
                operation(owner)
                write.value = CartUiState()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalArgumentException) {
                write.value = CartUiState(error = e.message ?: message)
            } catch (_: Exception) {
                write.value = CartUiState(error = message)
            }
        }
    }
}
