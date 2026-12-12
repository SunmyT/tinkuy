package com.proyecto.myapplicationtinkuy.data.remote

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.proyecto.myapplicationtinkuy.data.auth.AuthRepository
import javax.inject.Inject
import kotlinx.coroutines.tasks.await

internal class StockAdjustmentsRemote @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: AuthRepository
) {
    // Repone unidades del producto sin aplicar dos veces la misma operación.
    suspend fun replenish(uid: String, productId: String, operationId: String, quantity: Int) {
        require(quantity > 0)
        val product = firestore.collection("products").document(productId)
        val operation = product.collection("stockAdjustments").document(operationId)
        firestore.runTransaction { transaction ->
            require(auth.currentUser?.uid == uid)
            val current = transaction.get(product)
            require(current.get("ownerId") == uid) { "Solo el propietario puede reponer el stock." }
            val previous = transaction.get(operation)
            if (previous.exists()) {
                require(previous.get("quantity") == quantity.toLong() && previous.get("ownerId") == uid)
                return@runTransaction
            }
            val stock = current.get("stock") as? Long ?: error("Stock remoto no válido.")
            val reserved = current.get("reservedStock") as? Long ?: 0L
            require(stock in 0..(Int.MAX_VALUE.toLong() - quantity - reserved)) {
                "El stock disponible y reservado superaría el límite permitido."
            }
            transaction.update(product, mapOf("stock" to stock + quantity, "lastStockAdjustmentId" to operationId))
            transaction.set(operation, mapOf("ownerId" to uid, "quantity" to quantity,
                "createdAt" to FieldValue.serverTimestamp()))
        }.await()
    }
}
