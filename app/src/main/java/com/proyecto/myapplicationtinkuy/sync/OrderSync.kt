package com.proyecto.myapplicationtinkuy.sync

import com.proyecto.myapplicationtinkuy.model.quote.MAX_PROPOSAL_CENTS

import androidx.room.withTransaction
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestoreException
import com.proyecto.myapplicationtinkuy.BuildConfig
import com.proyecto.myapplicationtinkuy.data.auth.AuthRepository
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.local.dao.OrderWithItems
import com.proyecto.myapplicationtinkuy.data.local.entity.OrderEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.OrderEventEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.OrderItemEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.ProposalEntity
import com.proyecto.myapplicationtinkuy.data.remote.CommercialOrdersRemote
import com.proyecto.myapplicationtinkuy.data.remote.PurchaseOutcome
import com.proyecto.myapplicationtinkuy.model.order.OrderSourceType
import com.proyecto.myapplicationtinkuy.model.order.OrderStatus
import java.time.ZoneId
import java.time.Instant
import java.time.LocalDate
import com.proyecto.myapplicationtinkuy.model.order.MAX_CART_ORDER_LINES
import com.proyecto.myapplicationtinkuy.model.order.cartLineIds
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class OrderSync @Inject constructor(
    private val database: AppDatabase,
    private val remote: CommercialOrdersRemote,
    private val auth: AuthRepository
) : SyncParticipant {
    // Envía los cambios pendientes y recupera los datos remotos de la cuenta indicada.
    override suspend fun synchronize(uid: String) {
        if (!BuildConfig.COMMERCIAL_SYNC_ENABLED || !active(uid)) return
        val dao = database.orderDao()
        var retry = false
        for (candidate in dao.pending(uid)) {
            if (!active(uid)) return
            val order = candidate.order
            if (order.producerId == "unassigned" && order.sourceId.startsWith("sample-proposal:")) continue
            val creating = order.syncStatus == "PENDING_CREATE"
            val history = dao.eventHistory(order.id)
            val event = if (order.syncStatus == "PENDING_CREATE") history.firstOrNull() else history.lastOrNull()
            if (event != null && event.actorId != uid) continue
            val cartIds = if (order.sourceType == "CART") order.sourceId.cartLineIds() else emptyList()
            val validSource = if (order.sourceType == "CART") {
                cartIds.size == candidate.items.size && cartIds.size in 1..MAX_CART_ORDER_LINES && cartIds.all(::uuid)
            } else uuid(order.sourceId) && candidate.items.size == 1
            if (event == null || !validSource || order.producerId == "unassigned") {
                rememberError(uid, candidate, "El pedido requiere revisar su origen, productor o líneas.")
                continue
            }
            if (order.sourceType == "CART" && creating) {
                val unsynced = database.cartDao().findByOwner(uid)?.items.orEmpty().any {
                    it.id in cartIds && it.syncStatus != "SYNCED"
                }
                if (unsynced) {
                    retry = true
                    continue
                }
            }
            try {
                if (creating) {
                    val result = confirm(candidate, event, uid)
                    when (result) {
                        is PurchaseOutcome.Confirmed -> applyRemote(uid, remote.order(result.orderId), candidate)
                        is PurchaseOutcome.Rejected -> discardRejectedPurchase(database, candidate, result.reason) { active(uid) }
                    }
                } else {
                    val rejection = try {
                        remote.transition(candidate, event)
                        null
                    } catch (e: FirebaseFirestoreException) {
                        if (!e.definitiveRejection()) throw e
                        "Firestore rechazó el cambio de estado."
                    } catch (e: IllegalArgumentException) {
                        e.message ?: "El estado del pedido cambió."
                    }
                    applyRemote(uid, remote.order(order.id), candidate, event.id.takeIf { rejection != null }, rejection)
                }
            } catch (e: FirebaseFirestoreException) {
                retry = true
                rememberError(uid, candidate, e.message?.takeIf { e.code == FirebaseFirestoreException.Code.UNAVAILABLE }
                    ?: "Resultado pendiente de comprobar. Se reintentará con la misma clave.")
            }
        }
        for (snapshot in remote.participantOrders(uid)) {
            if (!active(uid)) return
            applyRemote(uid, snapshot)
        }
        if (retry && active(uid)) error("Hay confirmaciones pendientes de comprobar.")
    }

    // Confirma la operación y devuelve el pedido existente cuando ya se procesó.
    private suspend fun confirm(candidate: OrderWithItems, event: OrderEventEntity, uid: String): PurchaseOutcome {
        return try {
            remote.confirm(candidate, event, uid)
        } catch (e: FirebaseFirestoreException) {
            if (!e.definitiveRejection()) throw e
            remote.confirmedOrderId(candidate)?.let { PurchaseOutcome.Confirmed(it) }
                ?: PurchaseOutcome.Rejected("Firestore rechazó la compra. Revisa la línea antes de volver a intentarlo.")
        }
    }

    // Aplica los datos recibidos de Firestore al registro local.
    private suspend fun applyRemote(
        uid: String, doc: DocumentSnapshot, sent: OrderWithItems? = null,
        rejectedEvent: String? = null, rejection: String? = null
    ) {
        val incoming = decodeRemoteOrder(doc.id, doc.data ?: return, uid) ?: return
        val legacy = incoming.order.syncStatus == "REMOTE_HISTORY"
        val remoteEvents = try {
            remote.events(doc.id)
        } catch (e: FirebaseFirestoreException) {
            if (!legacy || e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw e
            emptyList()
        }
        val (events, duplicates) = mergedEvents(doc, remoteEvents)
        val latestId = (doc.get("lastEventId") as? String)?.let { "${doc.id}/event/$it" }
        val latest = events.firstOrNull { it.id == latestId }
        if (!legacy && latest?.toStatus != incoming.order.status || !active(uid)) return
        database.withTransaction {
            if (!active(uid)) return@withTransaction
            val dao = database.orderDao()
            val old = dao.findById(doc.id)
            val order = incoming.order
            val origin = dao.findBySource(order.buyerId, order.sourceType, order.sourceId)
            val replaceDraft = !legacy && order.buyerId == uid && origin != null &&
                origin == sent && origin.order.syncStatus == "PENDING_CREATE"
            if (origin != null && origin.order.id != doc.id && !replaceDraft) return@withTransaction
            if (old != null) {
                if (old.order.syncStatus !in setOf("SYNCED", "REMOTE_HISTORY") && old != sent) return@withTransaction
                if (old.order.buyerId != order.buyerId || old.order.producerId != order.producerId ||
                    old.order.sourceId != order.sourceId || old.order.sourceType != order.sourceType ||
                    (old.items.sortedBy { it.position } != incoming.items && !replaceDraft)) return@withTransaction
                if (latest != null && old.order.syncStatus == "SYNCED" &&
                    (dao.eventHistory(doc.id).lastOrNull()?.createdAt ?: 0) > latest.createdAt) return@withTransaction
            }
            if (replaceDraft && origin?.order?.id != doc.id) dao.deleteUnconfirmed(checkNotNull(origin).order.id)
            dao.saveOrder(order.copy(lastSyncError = rejection.takeUnless {
                rejectedEvent != null && events.any { event -> event.id == "${doc.id}/event/$rejectedEvent" }
            }))
            if (old == null || old.items != incoming.items) {
                if (old != null) dao.deleteOrderItems(order.id)
                dao.insertItems(incoming.items)
            }
            if (rejectedEvent != null) dao.removeDuplicateRemoteEvents(doc.id, listOf(rejectedEvent))
            if (duplicates.isNotEmpty()) dao.removeDuplicateRemoteEvents(doc.id, duplicates)
            dao.insertRemoteEvents(events)
            if (legacy) return@withTransaction
            if (order.sourceType == "CART" && order.buyerId == uid) {
                val cart = database.cartDao().findByOwner(uid)
                val ids = if (incoming.items.size == 1) listOf(order.sourceId) else order.sourceId.cartLineIds()
                val sold = ids.zip(incoming.items).toMap()
                val purchased = cart?.items.orEmpty().filter { sold[it.id]?.productId == it.productId }
                for (line in purchased) database.cartDao().deleteItem(uid, line.productId)
                if (purchased.isNotEmpty()) database.cartDao().setCheckoutId(uid, "cart:" + UUID.randomUUID())
            } else if (order.sourceType == "PROPOSAL") {
                val proposals = database.proposalDao()
                val offer = proposals.find(order.sourceId, uid)
                if (offer != null && offer.buyerId == order.buyerId && offer.producerId == order.producerId) {
                    proposals.upsert(offer.copy(status = "ACCEPTED", syncStatus = "SYNCED", lastSyncError = null))
                    val quotes = database.quoteDao()
                    val quote = quotes.find(order.buyerId, offer.requestId)
                    if (quote != null && quote.producerId == order.producerId && quote.syncStatus == "SYNCED") {
                        quotes.upsert(quote.copy(status = "ACCEPTED"))
                    }
                }
            }
        }
    }

    // Conserva un estado de error que puede actualizar la interfaz.
    private suspend fun rememberError(uid: String, candidate: OrderWithItems, message: String) {
        database.withTransaction {
            if (!active(uid)) return@withTransaction
            val dao = database.orderDao()
            if (candidate.order.lastSyncError != message && dao.findById(candidate.order.id) == candidate) {
                dao.saveOrder(candidate.order.copy(lastSyncError = message))
            }
        }
    }

    // Comprueba que la cuenta autenticada sigue siendo la indicada.
    private fun active(uid: String) = auth.currentUser?.uid == uid
}

// Clasifica los errores de Firestore que significan un rechazo definitivo.
private fun FirebaseFirestoreException.definitiveRejection(): Boolean =
    code == FirebaseFirestoreException.Code.PERMISSION_DENIED || code == FirebaseFirestoreException.Code.INVALID_ARGUMENT

// Descarta el intento rechazado para que la línea pueda volver a comprarse.
internal suspend fun discardRejectedPurchase(
    database: AppDatabase, candidate: OrderWithItems, reason: String, stillActive: () -> Boolean
) {
    database.withTransaction {
        val order = candidate.order
        val dao = database.orderDao()
        if (!stillActive() || order.syncStatus != "PENDING_CREATE" || dao.findById(order.id) != candidate) {
            return@withTransaction
        }
        if (order.sourceType == "CART") {
            database.cartDao().setCheckoutError(order.buyerId, "Compra rechazada. $reason")
            for (id in order.sourceId.cartLineIds()) {
                database.cartDao().recordCheckoutRejection(order.buyerId, id, reason)
            }
        } else if (order.sourceType == "PROPOSAL") {
            val proposals = database.proposalDao()
            val proposal = proposals.find(order.sourceId, order.buyerId)
            if (proposal != null && proposal.producerId == order.producerId && proposal.status == "ACCEPTED") {
                proposals.upsert(proposal.copy(status = "PENDING", syncStatus = "SYNCED", lastSyncError = reason))
            }
        }
        dao.deleteUnconfirmed(order.id)
    }
}

// Recupera la propuesta cuando no se completó la creación del pedido.
internal suspend fun restoreUnconfirmedProposalAcceptance(
    database: AppDatabase, uid: String, expected: ProposalEntity, reason: String
): Boolean = database.withTransaction {
    if (uid != expected.buyerId || expected.status != "ACCEPTED" || expected.syncStatus != "PENDING_UPDATE") {
        return@withTransaction false
    }
    val dao = database.proposalDao()
    val current = dao.find(expected.id, uid)
    if (current != expected || database.orderDao().findBySource(uid, "PROPOSAL", expected.id) != null) {
        return@withTransaction false
    }
    dao.upsert(expected.copy(status = "PENDING", syncStatus = "SYNCED", lastSyncError = reason))
    true
}

// Comprueba si el identificador tiene el formato UUID esperado.
private fun uuid(value: String) = runCatching { UUID.fromString(value).toString() == value }.getOrDefault(false)

// Lee un pedido remoto y conserva sus participantes, líneas e importes históricos.
internal fun decodeRemoteOrder(id: String, fields: Map<String, Any>, uid: String): OrderWithItems? {
    return with(fields) {
        val legacy = get("createdDate") != null
        if (!uuid(id) || (get("id") ?: id.takeIf { legacy }) != id) return null
        val buyer = (get("buyerId") as? String)?.takeIf { it.isNotBlank() } ?: return null
        val producer = (get("producerId") as? String)?.takeIf { it.isNotBlank() } ?: return null
        if (uid != buyer && (uid != producer || producer == "unassigned")) return null
        if (!legacy && (buyer == producer || producer == "unassigned")) return null
        val sourceType = (get("sourceType") as? String)?.takeIf { name -> OrderSourceType.entries.any { it.name == name } } ?: return null
        val sourceId = (get("sourceId") as? String)?.takeIf { it.isNotBlank() } ?: return null
        val status = (get("status") as? String)?.takeIf { name -> OrderStatus.entries.any { it.name == name } } ?: return null
        val day = if (legacy) {
            val date = get("createdDate")
            (date as? String)?.let { runCatching { LocalDate.parse(it).toEpochDay() }.getOrNull() }
                ?: (date as? Long)?.takeIf { it in 10957..47847 }
                ?: remoteMillis(date)?.let(::limaDay)
        } else remoteMillis(get("createdAt"))?.let(::limaDay)
        if (day == null) return null
        val rows = get("items") as? List<*> ?: return null
        if (rows.isEmpty()) return null
        val cartIds = sourceId.cartLineIds()
        if (!legacy && rows.size > 1 && (
            sourceType != "CART" || rows.size > MAX_CART_ORDER_LINES || cartIds.size != rows.size ||
                cartIds != cartIds.distinct().sorted() || !cartIds.all(::uuid)
        )) return null
        var subtotal = 0L
        val items = rows.mapIndexed { position, raw ->
            val row = raw as? Map<*, *> ?: return null
            if (!legacy && rows.size > 1 && row["cartId"] != cartIds.getOrNull(position)) return null
            val productId = row["productId"] as? String ?: return null
            val productName = (row["productName"] ?: row["name"].takeIf { legacy }) as? String ?: return null
            val quantity = (row["quantity"] as? Long)?.takeIf { it in 1..999 } ?: return null
            val price = (row["unitPriceCents"] as? Long)?.takeIf { it > 0 && it <= (Long.MAX_VALUE - subtotal) / quantity } ?: return null
            subtotal += price * quantity
            val original = (row["originalUnitPriceCents"] as? Long)
                ?.takeIf { !legacy && sourceType == "PROPOSAL" && it in 1..MAX_PROPOSAL_CENTS }
            OrderItemEntity(id, position, productId, quantity.toInt(), productName, price, original)
        }
        if (!legacy && items.distinctBy { it.productId }.size != items.size) return null
        val shipping = if (legacy) (get("shippingCents") as? Long)?.takeIf { it >= 0 } ?: return null else 0
        if (shipping > 214748364799L - subtotal || get("totalCents") != subtotal + shipping) return null
        return OrderWithItems(OrderEntity(id, buyer, producer, sourceType, sourceId, day, status, shipping,
            if (legacy) "REMOTE_HISTORY" else "SYNCED"), items)
    }
}

// Combina los eventos locales y remotos sin repetir los que ya se incorporaron.
private fun mergedEvents(order: DocumentSnapshot, documents: List<DocumentSnapshot>): Pair<List<OrderEventEntity>, List<String>> {
    val canonical = documents.mapNotNull { doc ->
        doc.data?.let { decodeRemoteOrderEvent(order.id, "${order.id}/event/${doc.id}", it) }
    }
    val byId = canonical.associateBy { it.id }.toMutableMap()
    val canonicalValues = canonical.map { it.copy(id = "") }.toSet()
    val duplicates = canonical.map { it.id.substringAfterLast('/') }.toMutableList()
    (order.get("events") as? List<*>)?.forEachIndexed { index, value ->
        val data = value as? Map<*, *> ?: return@forEachIndexed
        val originalId = data["id"] as? String
        val id = "${order.id}/legacy-event/${originalId ?: index}"
        val historical = decodeRemoteOrderEvent(order.id, id, data, embedded = true) ?: return@forEachIndexed
        if ("${order.id}/event/$originalId" in byId || historical.copy(id = "") in canonicalValues) duplicates.add(id)
        else byId.putIfAbsent(id, historical)
    }
    return byId.values.toList() to duplicates
}

// Lee la fecha, el actor y los estados de un evento remoto.
internal fun decodeRemoteOrderEvent(orderId: String, id: String, data: Map<*, *>, embedded: Boolean = false): OrderEventEntity? {
    val rawFrom = if (embedded && !data.containsKey("fromStatus")) data["from"] else data["fromStatus"]
    val from = rawFrom as? String
    if (from == null && rawFrom != null) return null
    val to = (data["toStatus"] ?: data["to"].takeIf { embedded }) as? String ?: return null
    if (OrderStatus.entries.none { it.name == to } || from != null && OrderStatus.entries.none { it.name == from }) return null
    return OrderEventEntity(id, orderId, from, to, data["actorId"] as? String ?: return null,
        remoteMillis(data["createdAt"]) ?: return null)
}

// Convierte la fecha a un día del calendario de Lima.
private fun limaDay(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneId.of("America/Lima")).toLocalDate().toEpochDay()
