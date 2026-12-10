package com.proyecto.myapplicationtinkuy.data.remote

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.proyecto.myapplicationtinkuy.data.local.dao.OrderWithItems
import com.proyecto.myapplicationtinkuy.data.local.entity.OrderEventEntity
import javax.inject.Inject
import kotlinx.coroutines.tasks.await

internal sealed interface PurchaseOutcome {
    data class Confirmed(val orderId: String) : PurchaseOutcome
    data class Rejected(val reason: String) : PurchaseOutcome
}

internal class CommercialOrdersRemote @Inject constructor(private val firestore: FirebaseFirestore) {
    suspend fun confirm(candidate: OrderWithItems, event: OrderEventEntity, uid: String): PurchaseOutcome {
        val order = candidate.order
        require(order.buyerId == uid && candidate.items.size == 1)
        val line = candidate.items.single()
        val orderRef = firestore.collection("orders").document(order.id)
        val claimRef = claim(order)
        val productRef = firestore.collection("products").document(line.productId)
        return firestore.runTransaction<PurchaseOutcome> { tx ->
            val claim = tx.get(claimRef)
            if (claim.exists()) {
                return@runTransaction PurchaseOutcome.Confirmed(claim.requireOrderId())
            }
            val listed = tx.get(productRef)
            if (listed.get("ownerId") != order.producerId || listed.get("isActive") != true ||
                listed.get("catalogVersion") != 1L || (listed.get("unit") as? String).isNullOrBlank()) {
                return@runTransaction PurchaseOutcome.Rejected("El producto ya no está disponible para esta compra.")
            }
            val stock = (listed.get("stock") as? Long)?.takeIf { it in 0..Int.MAX_VALUE.toLong() }
                ?: return@runTransaction PurchaseOutcome.Rejected("El producto no tiene stock verificable.")
            if (stock < line.quantity) {
                return@runTransaction PurchaseOutcome.Rejected("Stock insuficiente. Disponible al validar: $stock.")
            }
            val total = Math.multiplyExact(line.quantity.toLong(), line.unitPriceCents)
            val cartRef = if (order.sourceType == "CART") firestore.collection("users").document(uid)
                .collection("cartItems").document(order.sourceId) else null
            val offerRef = if (order.sourceType == "PROPOSAL") firestore.collection("proposals").document(order.sourceId) else null
            val requestRef = if (offerRef != null) {
                val offer = tx.get(offerRef)
                if (offer.get("unitPriceCents") != line.unitPriceCents ||
                    offer.get("originalUnitPriceCents") != line.originalUnitPriceCents ||
                    offer.get("totalCents") != total) {
                    return@runTransaction PurchaseOutcome.Rejected("Los importes ya no coinciden con la propuesta.")
                }
                val requestId = offer.getString("requestId")
                    ?: return@runTransaction PurchaseOutcome.Rejected("La propuesta ya no tiene una solicitud válida.")
                firestore.collection("quoteRequests").document(requestId)
            } else null
            if (requestRef != null) {
                val request = tx.get(requestRef)
                if (request.getString("activeProposalId") != order.sourceId ||
                    request.getString("status") !in setOf("PENDING", "PROPOSED")) {
                    return@runTransaction PurchaseOutcome.Rejected("La propuesta ya no es la respuesta activa.")
                }
            }
            if (cartRef != null) {
                val cart = tx.get(cartRef)
                if (cart.get("quantity") != line.quantity.toLong() || cart.get("productId") != line.productId) {
                    return@runTransaction PurchaseOutcome.Rejected("La línea del carrito cambió antes de confirmar.")
                }
            }
            val item = mutableMapOf<String, Any>("productId" to line.productId, "productName" to line.productName,
                "quantity" to line.quantity, "unitPriceCents" to line.unitPriceCents)
            if (offerRef != null) line.originalUnitPriceCents?.let { item["originalUnitPriceCents"] = it }
            tx.set(orderRef, mapOf(
                "id" to order.id, "buyerId" to uid, "producerId" to order.producerId,
                "sourceType" to order.sourceType, "sourceId" to order.sourceId,
                "items" to listOf(item),
                "totalCents" to total, "status" to "PENDING", "lastEventId" to event.id,
                "createdAt" to FieldValue.serverTimestamp(), "updatedAt" to FieldValue.serverTimestamp()
            ))
            tx.set(claimRef, mapOf("orderId" to order.id))
            val reserved = listed.get("reservedStock") as? Long ?: 0L
            tx.update(productRef, mapOf("stock" to stock - line.quantity, "stockOrderId" to order.id,
                "reservedStock" to Math.addExact(reserved, line.quantity.toLong())))
            tx.set(orderRef.collection("events").document(event.id), eventFields(event))
            if (cartRef != null) tx.delete(cartRef)
            if (offerRef != null && requestRef != null) {
                tx.update(offerRef, mapOf("status" to "ACCEPTED", "orderId" to order.id))
                tx.update(requestRef, mapOf("status" to "ACCEPTED", "orderId" to order.id))
            }
            PurchaseOutcome.Confirmed(order.id)
        }.await()
    }

    suspend fun confirmedOrderId(candidate: OrderWithItems): String? =
        claim(candidate.order).get(Source.SERVER).await().let { if (it.exists()) it.requireOrderId() else null }

    private fun claim(order: com.proyecto.myapplicationtinkuy.data.local.entity.OrderEntity) =
        firestore.collection("users").document(order.buyerId).collection("orderOperations")
            .document("${order.sourceType}_${order.sourceId}")

    private fun DocumentSnapshot.requireOrderId() =
        checkNotNull(getString("orderId")?.takeIf { it.isNotBlank() }) { "La clave de operación no identifica un pedido." }

    suspend fun transition(candidate: OrderWithItems, event: OrderEventEntity) {
        require(candidate.order.syncStatus != "REMOTE_HISTORY") { "El pedido histórico es de solo lectura." }
        val document = firestore.collection("orders").document(candidate.order.id)
        val eventRef = document.collection("events").document(event.id)
        firestore.runTransaction { tx ->
            val current = tx.get(document)
            require(current.get("createdDate") == null) { "El pedido histórico es de solo lectura." }
            val committed = tx.get(eventRef)
            if (committed.exists()) {
                require(committed.get("actorId") == event.actorId && committed.get("fromStatus") == event.fromStatus &&
                    committed.get("toStatus") == event.toStatus)
                return@runTransaction
            }
            require(current.getString("status") == event.fromStatus) { "El estado cambió en otro dispositivo." }
            if (event.toStatus in setOf("CANCELED", "IN_PRODUCTION")) {
                val line = candidate.items.single()
                val product = firestore.collection("products").document(line.productId)
                val inventory = tx.get(product)
                val stock = requireNotNull(inventory.getLong("stock"))
                val reserved = requireNotNull(inventory.getLong("reservedStock"))
                require(reserved >= line.quantity)
                tx.update(product, mapOf(
                    "stock" to if (event.toStatus == "CANCELED") Math.addExact(stock, line.quantity.toLong()) else stock,
                    "reservedStock" to reserved - line.quantity,
                    "stockOrderId" to candidate.order.id
                ))
            }
            tx.update(document, mapOf("status" to event.toStatus, "lastEventId" to event.id,
                "updatedAt" to FieldValue.serverTimestamp()))
            tx.set(eventRef, eventFields(event))
        }.await()
    }

    suspend fun order(id: String) = firestore.collection("orders").document(id).get(Source.SERVER).await()

    suspend fun participantOrders(uid: String): List<DocumentSnapshot> {
        val orders = firestore.collection("orders")
        return (orders.whereEqualTo("buyerId", uid).get(Source.SERVER).await().documents +
            orders.whereEqualTo("producerId", uid).get(Source.SERVER).await().documents).distinctBy { it.id }
    }

    suspend fun events(orderId: String) = firestore.collection("orders").document(orderId)
        .collection("events").get(Source.SERVER).await().documents

    private fun eventFields(event: OrderEventEntity): Map<String, Any?> = mapOf(
        "actorId" to event.actorId, "fromStatus" to event.fromStatus, "toStatus" to event.toStatus,
        "createdAt" to FieldValue.serverTimestamp()
    )
}
