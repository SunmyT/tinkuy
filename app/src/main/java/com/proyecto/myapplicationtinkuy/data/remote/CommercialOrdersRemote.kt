package com.proyecto.myapplicationtinkuy.data.remote

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.proyecto.myapplicationtinkuy.data.local.dao.OrderWithItems
import com.proyecto.myapplicationtinkuy.data.local.entity.OrderEventEntity
import com.proyecto.myapplicationtinkuy.model.order.MAX_CART_ORDER_LINES
import com.proyecto.myapplicationtinkuy.model.order.cartLineIds
import javax.inject.Inject
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

internal sealed interface PurchaseOutcome {
    data class Confirmed(val orderId: String) : PurchaseOutcome
    data class Rejected(val reason: String) : PurchaseOutcome
}

internal class CommercialOrdersRemote @Inject constructor(private val firestore: FirebaseFirestore) {
    // Escucha las unidades vendidas por producto sin consultar los pedidos privados.
    fun observeSoldUnits(): Flow<Map<String, Long>> = callbackFlow {
        val listener = firestore.collection("products").whereGreaterThan("soldUnits", 0L)
            .addSnapshotListener { snapshot, _ ->
                if (snapshot != null) {
                    trySend(snapshot.documents.associate { it.id to (it.getLong("soldUnits") ?: 0L) })
                }
            }
        awaitClose { listener.remove() }
    }

    // Confirma la operación y devuelve el pedido existente cuando ya se procesó.
    suspend fun confirm(candidate: OrderWithItems, event: OrderEventEntity, uid: String): PurchaseOutcome {
        val order = candidate.order
        val lines = candidate.items.sortedBy { it.position }
        require(order.buyerId == uid && lines.size in 1..MAX_CART_ORDER_LINES)
        val cartIds = if (order.sourceType == "CART") order.sourceId.cartLineIds() else emptyList()
        require(if (order.sourceType == "CART") cartIds.size == lines.size else lines.size == 1)
        val orderRef = firestore.collection("orders").document(order.id)
        val claimRef = claim(order)
        val products = lines.map { firestore.collection("products").document(it.productId) }
        val cart = cartIds.map { firestore.collection("users").document(uid).collection("cartItems").document(it) }
        return firestore.runTransaction<PurchaseOutcome> { tx ->
            val claim = tx.get(claimRef)
            if (claim.exists()) {
                return@runTransaction PurchaseOutcome.Confirmed(claim.requireOrderId())
            }
            val inventory = products.map { tx.get(it) }
            for ((index, line) in lines.withIndex()) {
                val listed = inventory[index]
                if (listed.get("ownerId") != order.producerId || listed.get("isActive") != true ||
                    listed.get("retired") == true || listed.get("catalogVersion") != 1L ||
                    (listed.get("unit") as? String).isNullOrBlank() || listed.getString("name") != line.productName) {
                    return@runTransaction PurchaseOutcome.Rejected("Producto no disponible: " + line.productName)
                }
                val stock = listed.getLong("stock") ?: 0L
                if (stock < line.quantity) {
                    return@runTransaction PurchaseOutcome.Rejected("Stock insuficiente ($stock): " + line.productName)
                }
                if (cart.isNotEmpty()) {
                    val row = tx.get(cart[index])
                    if (row.get("quantity") != line.quantity.toLong() || row.get("productId") != line.productId) {
                        return@runTransaction PurchaseOutcome.Rejected("Cambió la línea del carrito: " + line.productName)
                    }
                    if (listed.getLong("priceCents") != line.unitPriceCents) {
                        return@runTransaction PurchaseOutcome.Rejected("Cambió el precio de " + line.productName)
                    }
                }
            }
            // Suma los subtotales de las líneas en céntimos para conservar el importe de la compra.
            val total = lines.sumOf { Math.multiplyExact(it.quantity.toLong(), it.unitPriceCents) }
            val offerRef = if (order.sourceType == "PROPOSAL") firestore.collection("proposals").document(order.sourceId) else null
            val requestRef = offerRef?.let {
                val offer = tx.get(it)
                val line = lines.single()
                if (offer.get("unitPriceCents") != line.unitPriceCents ||
                    offer.get("originalUnitPriceCents") != line.originalUnitPriceCents || offer.get("totalCents") != total) {
                    return@runTransaction PurchaseOutcome.Rejected("Los importes ya no coinciden con la propuesta.")
                }
                val requestId = offer.getString("requestId")
                    ?: return@runTransaction PurchaseOutcome.Rejected("La propuesta no tiene una solicitud válida.")
                val reference = firestore.collection("quoteRequests").document(requestId)
                val request = tx.get(reference)
                if (request.getString("activeProposalId") != order.sourceId ||
                    request.getString("status") !in setOf("PENDING", "PROPOSED")) {
                    return@runTransaction PurchaseOutcome.Rejected("La propuesta ya no es la respuesta activa.")
                }
                reference
            }
            val items = lines.mapIndexed { index, line ->
                buildMap<String, Any> {
                    put("productId", line.productId)
                    put("productName", line.productName)
                    put("quantity", line.quantity)
                    put("unitPriceCents", line.unitPriceCents)
                    if (lines.size > 1) put("cartId", cartIds[index])
                    if (offerRef != null) line.originalUnitPriceCents?.let { put("originalUnitPriceCents", it) }
                }
            }
            tx.set(orderRef, mapOf(
                "id" to order.id, "buyerId" to uid, "producerId" to order.producerId,
                "sourceType" to order.sourceType, "sourceId" to order.sourceId,
                "items" to items,
                "totalCents" to total, "status" to "PENDING", "lastEventId" to event.id,
                "createdAt" to FieldValue.serverTimestamp(), "updatedAt" to FieldValue.serverTimestamp()
            ))
            tx.set(claimRef, mapOf("orderId" to order.id))
            if (cartIds.size > 1) {
                val operations = claimRef.parent
                cartIds.forEach { cartId -> tx.set(operations.document("CART_$cartId"), mapOf("orderId" to order.id)) }
            }
            for ((index, line) in lines.withIndex()) {
                val listed = inventory[index]
                // Pasa las unidades disponibles a la reserva del mismo pedido dentro de la transacción.
                tx.update(products[index], mapOf(
                    "stock" to requireNotNull(listed.getLong("stock")) - line.quantity,
                    "reservedStock" to Math.addExact(listed.getLong("reservedStock") ?: 0L, line.quantity.toLong()),
                    "stockOrderId" to order.id
                ))
            }
            tx.set(orderRef.collection("events").document(event.id), eventFields(event))
            cart.forEach { tx.delete(it) }
            if (offerRef != null && requestRef != null) {
                tx.update(offerRef, mapOf("status" to "ACCEPTED", "orderId" to order.id))
                tx.update(requestRef, mapOf("status" to "ACCEPTED", "orderId" to order.id))
            }
            PurchaseOutcome.Confirmed(order.id)
        }.await()
    }

    // Consulta el identificador del pedido que ya quedó confirmado.
    suspend fun confirmedOrderId(candidate: OrderWithItems): String? {
        return claim(candidate.order).get(Source.SERVER).await().let { if (it.exists()) it.requireOrderId() else null }
    }

    // Busca el recibo que relaciona el origen de la compra con su pedido.
    private fun claim(order: com.proyecto.myapplicationtinkuy.data.local.entity.OrderEntity) =
        firestore.collection("users").document(order.buyerId).collection("orderOperations")
            .document("${order.sourceType}_${order.sourceId}")

    // Obtiene el pedido asociado al recibo y comprueba que el identificador sea válido.
    private fun DocumentSnapshot.requireOrderId() =
        checkNotNull(getString("orderId")?.takeIf { it.isNotBlank() }) { "La clave de operación no identifica un pedido." }

    // Guarda el cambio de estado junto con el evento y los ajustes que corresponden al pedido.
    suspend fun transition(candidate: OrderWithItems, event: OrderEventEntity) {
        require(candidate.order.syncStatus != "REMOTE_HISTORY") { "El pedido histórico es de solo lectura." }
        val document = firestore.collection("orders").document(candidate.order.id)
        val eventRef = document.collection("events").document(event.id)
        firestore.runTransaction { tx ->
            val current = tx.get(document)
            require(current.get("createdDate") == null) { "El pedido histórico es de solo lectura." }
            // Si el evento ya existe, conserva la operación anterior y no vuelve a sumar ventas.
            val committed = tx.get(eventRef)
            if (committed.exists()) {
                require(committed.get("actorId") == event.actorId && committed.get("fromStatus") == event.fromStatus &&
                    committed.get("toStatus") == event.toStatus)
                return@runTransaction
            }
            require(current.getString("status") == event.fromStatus) { "El estado cambió en otro dispositivo." }
            if (event.toStatus in setOf("CONFIRMED", "CANCELED", "IN_PRODUCTION")) {
                val inventory = candidate.items.map { line ->
                    val reference = firestore.collection("products").document(line.productId)
                    reference to tx.get(reference)
                }
                for ((index, line) in candidate.items.withIndex()) {
                    val (reference, snapshot) = inventory[index]
                    val quantity = line.quantity.toLong()
                    val changes = mutableMapOf<String, Any>("stockOrderId" to candidate.order.id)
                    // Al cancelar se devuelven las unidades al stock. Al iniciar producción se consume la reserva.
                    if (event.toStatus != "CONFIRMED") {
                        val stock = requireNotNull(snapshot.getLong("stock"))
                        val reserved = requireNotNull(snapshot.getLong("reservedStock"))
                        require(reserved >= quantity)
                        changes["stock"] = if (event.toStatus == "CANCELED") Math.addExact(stock, quantity) else stock
                        changes["reservedStock"] = reserved - quantity
                    }
                    // Cuenta las unidades al confirmar y las descuenta si ese pedido se cancela después.
                    val soldUnits = snapshot.getLong("soldUnits") ?: 0L
                    if (event.toStatus == "CONFIRMED") changes["soldUnits"] = Math.addExact(soldUnits, quantity)
                    if (event.fromStatus == "CONFIRMED" && event.toStatus == "CANCELED") {
                        changes["soldUnits"] = Math.subtractExact(soldUnits, quantity)
                    }
                    tx.update(reference, changes)
                }
            }
            tx.update(document, mapOf("status" to event.toStatus, "lastEventId" to event.id,
                "updatedAt" to FieldValue.serverTimestamp()))
            tx.set(eventRef, eventFields(event))
        }.await()
    }

    // Consulta el documento remoto del pedido indicado.
    suspend fun order(id: String) = firestore.collection("orders").document(id).get(Source.SERVER).await()

    // Consulta en Firestore solo los documentos donde participa la cuenta actual.
    suspend fun participantOrders(uid: String): List<DocumentSnapshot> {
        val orders = firestore.collection("orders")
        return (orders.whereEqualTo("buyerId", uid).get(Source.SERVER).await().documents +
            orders.whereEqualTo("producerId", uid).get(Source.SERVER).await().documents).distinctBy { it.id }
    }

    // Lee los cambios de estado del pedido desde Firestore.
    suspend fun events(orderId: String) = firestore.collection("orders").document(orderId)
        .collection("events").get(Source.SERVER).await().documents

    // Prepara los campos del cambio de estado que se enviará a Firestore.
    private fun eventFields(event: OrderEventEntity): Map<String, Any?> = mapOf(
        "actorId" to event.actorId, "fromStatus" to event.fromStatus, "toStatus" to event.toStatus,
        "createdAt" to FieldValue.serverTimestamp()
    )
}
