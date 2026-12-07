package com.proyecto.myapplicationtinkuy.sync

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
import com.proyecto.myapplicationtinkuy.data.remote.CommercialOrdersRemote
import com.proyecto.myapplicationtinkuy.model.order.OrderSourceType
import com.proyecto.myapplicationtinkuy.model.order.OrderStatus
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class OrderSync @Inject constructor(
    private val database: AppDatabase,
    private val remote: CommercialOrdersRemote,
    private val auth: AuthRepository
) : SyncParticipant {
    override suspend fun synchronize(uid: String) {
        if (!BuildConfig.COMMERCIAL_SYNC_ENABLED || !active(uid)) return
        val dao = database.orderDao()
        var waitingForCart = false
        for (candidate in dao.pending(uid)) {
            if (!active(uid)) return
            val order = candidate.order
            val history = dao.eventHistory(order.id)
            val event = if (order.syncStatus == "PENDING_CREATE") history.firstOrNull() else history.lastOrNull()
            if (event == null || candidate.items.size != 1 || !uuid(order.sourceId) ||
                order.producerId == "unassigned" || event.actorId != uid) continue
            if (order.sourceType == "CART" && order.syncStatus == "PENDING_CREATE") {
                val line = database.cartDao().findByOwner(uid)?.items?.firstOrNull { it.id == order.sourceId }
                if (line != null && line.syncStatus != "SYNCED") {
                    waitingForCart = true
                    continue
                }
            }
            try {
                if (order.syncStatus == "PENDING_CREATE") remote.confirm(candidate, event, uid)
                else remote.transition(candidate, event)
                applyRemote(uid, remote.order(order.id), candidate)
            } catch (e: FirebaseFirestoreException) {
                if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED &&
                    e.code != FirebaseFirestoreException.Code.INVALID_ARGUMENT) throw e
                rememberError(uid, candidate, "Firestore rechazó el pedido o el cambio de estado.")
            } catch (e: IllegalArgumentException) {
                rememberError(uid, candidate, e.message ?: "El pedido ya no coincide con el origen.")
            }
        }
        for (snapshot in remote.participantOrders(uid)) {
            if (!active(uid)) return
            applyRemote(uid, snapshot)
        }
        if (waitingForCart && active(uid)) error("Las líneas del carrito aún están pendientes de sincronización.")
    }

    private suspend fun applyRemote(uid: String, doc: DocumentSnapshot, sent: OrderWithItems? = null) {
        val incoming = doc.toOrder(uid) ?: return
        val events = remote.events(doc.id).mapNotNull { it.toEvent(doc.id) }
        val latest = events.firstOrNull { it.id == doc.getString("lastEventId") } ?: return
        if (latest.toStatus != incoming.order.status || !active(uid)) return
        database.withTransaction {
            if (!active(uid)) return@withTransaction
            val dao = database.orderDao()
            val old = dao.findById(doc.id)
            val order = incoming.order
            val origin = dao.findBySource(order.buyerId, order.sourceType, order.sourceId)
            if (origin != null && origin.order.id != doc.id) return@withTransaction
            if (old != null) {
                if (old.order.syncStatus != "SYNCED" && old != sent) return@withTransaction
                if (old.order.buyerId != order.buyerId || old.order.producerId != order.producerId ||
                    old.order.sourceId != order.sourceId || old.order.sourceType != order.sourceType ||
                    old.items != incoming.items) return@withTransaction
                if (old.order.syncStatus == "SYNCED" &&
                    (dao.eventHistory(doc.id).lastOrNull()?.createdAt ?: 0) > latest.createdAt) return@withTransaction
            }
            dao.saveOrder(order)
            if (old == null) dao.insertItems(incoming.items)
            dao.insertRemoteEvents(events)
            if (order.sourceType == "CART" && order.buyerId == uid) {
                val cart = database.cartDao().findByOwner(uid)
                val line = cart?.items?.firstOrNull { it.id == order.sourceId }
                val sold = incoming.items.single()
                if (line != null && line.productId == sold.productId && line.quantity == sold.quantity) {
                    database.cartDao().deleteItem(uid, line.productId)
                    database.cartDao().setCheckoutId(uid, "cart:" + UUID.randomUUID())
                }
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

    private suspend fun rememberError(uid: String, candidate: OrderWithItems, message: String) {
        database.withTransaction {
            if (!active(uid)) return@withTransaction
            val dao = database.orderDao()
            if (dao.findById(candidate.order.id) == candidate) dao.saveOrder(candidate.order.copy(lastSyncError = message))
        }
    }

    private fun active(uid: String) = auth.currentUser?.uid == uid
    private fun uuid(value: String) = runCatching { UUID.fromString(value).toString() == value }.getOrDefault(false)

    private fun DocumentSnapshot.toOrder(uid: String): OrderWithItems? {
        if (getString("id") != id || !uuid(id)) return null
        val buyer = getString("buyerId") ?: return null
        val producer = getString("producerId") ?: return null
        if (uid != buyer && uid != producer || buyer == producer || producer == "unassigned") return null
        val sourceType = getString("sourceType")?.takeIf { name -> OrderSourceType.entries.any { it.name == name } } ?: return null
        val sourceId = getString("sourceId") ?: return null
        val status = getString("status")?.takeIf { name -> OrderStatus.entries.any { it.name == name } } ?: return null
        val day = getTimestamp("createdAt")?.toDate()?.toInstant()?.atZone(ZoneId.of("America/Lima"))
            ?.toLocalDate()?.toEpochDay() ?: return null
        val rows = get("items") as? List<*> ?: return null
        val row = rows.singleOrNull() as? Map<*, *> ?: return null
        val productId = row["productId"] as? String ?: return null
        val productName = row["productName"] as? String ?: return null
        val quantity = (row["quantity"] as? Long)?.takeIf { it in 1..999 } ?: return null
        val price = (row["unitPriceCents"] as? Long)?.takeIf { it > 0 && it <= Long.MAX_VALUE / quantity } ?: return null
        if (getLong("totalCents") != price * quantity) return null
        return OrderWithItems(OrderEntity(id, buyer, producer, sourceType, sourceId, day, status, 0, "SYNCED"),
            listOf(OrderItemEntity(id, 0, productId, quantity.toInt(), productName, price)))
    }

    private fun DocumentSnapshot.toEvent(orderId: String): OrderEventEntity? {
        val from = getString("fromStatus")
        val to = getString("toStatus") ?: return null
        if (OrderStatus.entries.none { it.name == to } || from != null && OrderStatus.entries.none { it.name == from }) return null
        return OrderEventEntity(id, orderId, from, to, getString("actorId") ?: return null,
            getTimestamp("createdAt")?.toDate()?.time ?: return null)
    }
}
