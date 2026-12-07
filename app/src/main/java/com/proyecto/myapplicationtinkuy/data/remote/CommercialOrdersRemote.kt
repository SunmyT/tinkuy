package com.proyecto.myapplicationtinkuy.data.remote

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.proyecto.myapplicationtinkuy.data.local.dao.OrderWithItems
import com.proyecto.myapplicationtinkuy.data.local.entity.OrderEventEntity
import javax.inject.Inject
import kotlinx.coroutines.tasks.await

internal class CommercialOrdersRemote @Inject constructor(private val firestore: FirebaseFirestore) {
    suspend fun confirm(candidate: OrderWithItems, event: OrderEventEntity, uid: String) {
        val order = candidate.order
        require(order.buyerId == uid && candidate.items.size == 1)
        val line = candidate.items.single()
        val orderRef = firestore.collection("orders").document(order.id)
        val claimRef = firestore.collection("users").document(uid).collection("orderOperations")
            .document("${order.sourceType}_${order.sourceId}")
        val productRef = firestore.collection("products").document(line.productId)
        firestore.runTransaction { tx ->
            val claim = tx.get(claimRef)
            if (claim.exists()) {
                require(claim.getString("orderId") == order.id) { "El origen ya se utilizó en otro pedido." }
                return@runTransaction
            }
            val listed = tx.get(productRef)
            require(listed.getString("ownerId") == order.producerId && listed.getBoolean("isActive") == true)
            val stock = requireNotNull(listed.getLong("stock"))
            require(stock >= line.quantity) { "Stock insuficiente." }
            val total = Math.multiplyExact(line.quantity.toLong(), line.unitPriceCents)
            val cartRef = if (order.sourceType == "CART") firestore.collection("users").document(uid)
                .collection("cartItems").document(order.sourceId) else null
            val offerRef = if (order.sourceType == "PROPOSAL") firestore.collection("proposals").document(order.sourceId) else null
            val requestRef = if (offerRef != null) {
                val offer = tx.get(offerRef)
                require(offer.getString("requestId") != null)
                firestore.collection("quoteRequests").document(requireNotNull(offer.getString("requestId")))
            } else null
            if (requestRef != null) tx.get(requestRef)
            if (cartRef != null) {
                val cart = tx.get(cartRef)
                require(cart.getLong("quantity") == line.quantity.toLong() && cart.getString("productId") == line.productId)
            }
            tx.set(orderRef, mapOf(
                "id" to order.id, "buyerId" to uid, "producerId" to order.producerId,
                "sourceType" to order.sourceType, "sourceId" to order.sourceId,
                "items" to listOf(mapOf("productId" to line.productId, "productName" to line.productName,
                    "quantity" to line.quantity, "unitPriceCents" to line.unitPriceCents)),
                "totalCents" to total, "status" to "PENDING", "lastEventId" to event.id,
                "createdAt" to FieldValue.serverTimestamp(), "updatedAt" to FieldValue.serverTimestamp()
            ))
            tx.set(claimRef, mapOf("orderId" to order.id))
            tx.update(productRef, mapOf("stock" to stock - line.quantity, "stockOrderId" to order.id))
            tx.set(orderRef.collection("events").document(event.id), eventFields(event))
            if (cartRef != null) tx.delete(cartRef)
            if (offerRef != null && requestRef != null) {
                tx.update(offerRef, mapOf("status" to "ACCEPTED", "orderId" to order.id))
                tx.update(requestRef, mapOf("status" to "ACCEPTED", "orderId" to order.id))
            }
        }.await()
    }

    suspend fun transition(candidate: OrderWithItems, event: OrderEventEntity) {
        val document = firestore.collection("orders").document(candidate.order.id)
        firestore.runTransaction { tx ->
            val current = tx.get(document)
            if (current.getString("lastEventId") == event.id) return@runTransaction
            require(current.getString("status") == event.fromStatus) { "El estado cambió en otro dispositivo." }
            if (event.toStatus == "CANCELED") {
                val line = candidate.items.single()
                val product = firestore.collection("products").document(line.productId)
                val stock = requireNotNull(tx.get(product).getLong("stock"))
                tx.update(product, mapOf("stock" to Math.addExact(stock, line.quantity.toLong()), "stockOrderId" to candidate.order.id))
            }
            tx.update(document, mapOf("status" to event.toStatus, "lastEventId" to event.id,
                "updatedAt" to FieldValue.serverTimestamp()))
            tx.set(document.collection("events").document(event.id), eventFields(event))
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
