package com.proyecto.myapplicationtinkuy.sync

import androidx.room.withTransaction
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Source
import com.google.firebase.Timestamp
import com.proyecto.myapplicationtinkuy.BuildConfig
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import com.proyecto.myapplicationtinkuy.data.auth.AuthRepository
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.local.entity.CartEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.CartItemEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.QuoteEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.ProposalEntity
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Singleton
internal class SunmySync @Inject constructor(
    private val database: AppDatabase,
    private val firestore: FirebaseFirestore,
    private val auth: AuthRepository
) : SyncParticipant {
    private val mutex = Mutex()

    override suspend fun synchronize(uid: String) = mutex.withLock {
        if (auth.currentUser?.uid != uid) return@withLock
        syncCart(uid)
        syncQuotes(uid)
        syncProposals(uid)
    }

    private suspend fun syncCart(uid: String) {
        val dao = database.cartDao()
        val remote = firestore.collection("users").document(uid).collection("cartItems")
        for (item in dao.findByOwner(uid)?.items.orEmpty()) {
            if (auth.currentUser?.uid != uid) return
            when (item.syncStatus) {
                "SYNCED" -> continue
                "PENDING_DELETE" -> remote.document(item.id).delete().await()
                else -> remote.document(item.id).set(mapOf(
                    "id" to item.id, "userId" to uid, "productId" to item.productId,
                    "quantity" to item.quantity, "updatedAt" to item.updatedAt
                )).await()
            }
            database.withTransaction {
                val current = dao.findByOwner(uid)?.items?.firstOrNull { it.productId == item.productId }
                if (current == item) {
                    if (item.syncStatus == "PENDING_DELETE") dao.deleteItem(uid, item.productId)
                    else dao.upsertItem(item.copy(syncStatus = "SYNCED"))
                }
            }
        }
        val documents = remote.get(Source.SERVER).await().documents
        if (auth.currentUser?.uid != uid) return
        val remoteIds = documents.mapTo(mutableSetOf()) { it.id }
        val incoming = documents.mapNotNull { doc ->
            val product = doc.getString("productId") ?: return@mapNotNull null
            val quantity = doc.getLong("quantity")?.takeIf { it in 1..999 } ?: return@mapNotNull null
            if (doc.getString("userId") != uid) return@mapNotNull null
            CartItemEntity(uid, product, quantity.toInt(), doc.id, doc.getLong("updatedAt") ?: 0, "SYNCED")
        }
        database.withTransaction {
            val cart = dao.findByOwner(uid)
            if (cart == null) dao.insertCart(CartEntity(uid, checkoutId()))
            var changed = false
            val local = cart?.items.orEmpty().associateBy { it.productId }
            for (item in local.values) {
                if (item.syncStatus == "SYNCED" && item.id !in remoteIds) {
                    dao.deleteItem(uid, item.productId)
                    changed = true
                }
            }
            for ((product, remoteItems) in incoming.groupBy { it.productId }) {
                val item = remoteItems.maxWith(compareBy({ it.updatedAt }, { it.id }))
                val old = local[product]
                if (old == null || old.syncStatus == "SYNCED" &&
                    (old.id !in remoteIds || item.updatedAt >= old.updatedAt) && old != item) {
                    dao.upsertItem(item)
                    changed = true
                }
            }
            if (changed) dao.setCheckoutId(uid, checkoutId())
        }
        if (BuildConfig.COMMERCIAL_SYNC_ENABLED) {
            for ((product, copies) in incoming.groupBy { it.productId }.filterValues { it.size > 1 }) {
                if (auth.currentUser?.uid != uid) return
                val winner = copies.maxWith(compareBy({ it.updatedAt }, { it.id }))
                val current = dao.findByOwner(uid)?.items?.firstOrNull { it.productId == product }
                if (current != winner) continue
                for (stale in copies.filter { it.id != winner.id }) {
                    if (auth.currentUser?.uid != uid) return
                    firestore.runTransaction { tx ->
                        val keep = tx.get(remote.document(winner.id))
                        val removeRef = remote.document(stale.id)
                        val remove = tx.get(removeRef)
                        if (keep.exists() && remove.exists() &&
                            keep.getString("userId") == uid && remove.getString("userId") == uid &&
                            keep.getString("productId") == product && remove.getString("productId") == product &&
                            keep.getLong("updatedAt") == winner.updatedAt && remove.getLong("updatedAt") == stale.updatedAt &&
                            keep.getLong("quantity") == winner.quantity.toLong() &&
                            remove.getLong("quantity") == stale.quantity.toLong()) tx.delete(removeRef)
                    }.await()
                }
            }
        }
    }

    private suspend fun syncQuotes(uid: String) {
        val dao = database.quoteDao()
        val remote = firestore.collection("quoteRequests")
        val known = participantDocuments("quoteRequests", uid).associateBy { it.id }
        for (quote in dao.pending(uid)) {
            if (auth.currentUser?.uid != uid) return
            val document = remote.document(quote.requestId)
            val existing = known[quote.requestId]
            if (existing == null) {
                document.set(mapOf(
                "id" to quote.requestId, "buyerId" to uid, "producerId" to quote.producerId,
                "productId" to quote.productId, "quantity" to quote.quantity, "details" to quote.note,
                "status" to quote.status, "createdAt" to quote.createdAtMillis, "updatedAt" to quote.updatedAt
                )).await()
            } else if (existing.getString("buyerId") != uid ||
                existing.getString("producerId") != quote.producerId ||
                existing.getString("productId") != quote.productId ||
                existing.getLong("quantity") != quote.quantity.toLong() ||
                existing.getString("details") != quote.note) continue
            database.withTransaction {
                if (dao.find(uid, quote.requestId) == quote) dao.upsert(quote.copy(syncStatus = "SYNCED"))
            }
        }
        for (doc in participantDocuments("quoteRequests", uid)) {
            if (auth.currentUser?.uid != uid) return
            val buyer = doc.getString("buyerId") ?: continue
            val producer = doc.getString("producerId") ?: continue
            val productId = doc.getString("productId") ?: continue
            val quantity = doc.getLong("quantity")?.takeIf { it in 1..Int.MAX_VALUE } ?: continue
            val status = doc.getString("status")?.takeIf {
                it in setOf("PENDING", "PROPOSED", "ACCEPTED", "REJECTED", "CANCELED")
            } ?: continue
            if (uid != buyer && uid != producer) continue
            database.withTransaction {
                val old = dao.find(buyer, doc.id)
                val updated = doc.getLong("updatedAt") ?: 0
                if (old != null && (old.syncStatus != "SYNCED" || old.updatedAt > updated)) return@withTransaction
                val product = database.productDao().getById(productId)
                dao.upsert(QuoteEntity(
                    buyer, doc.id, productId, old?.title ?: product?.name ?: productId,
                    old?.producer ?: product?.producer.orEmpty(), quantity.toInt(),
                    doc.getString("details").orEmpty(), doc.getLong("createdAt") ?: updated,
                    producer, status, updated, "SYNCED"
                ))
            }
        }
    }

    private suspend fun syncProposals(uid: String) {
        val dao = database.proposalDao()
        val remote = firestore.collection("proposals")
        val known = participantDocuments("proposals", uid).associateBy { it.id }
        for (proposal in dao.pending(uid)) {
            if (auth.currentUser?.uid != uid) return
            // Acceptance stays local until the server can validate and create the order.
            if (proposal.status == "ACCEPTED" || proposal.id.startsWith("sample-")) continue
            if (proposal.syncStatus == "PENDING_CREATE" && proposal.producerId != uid) continue
            val request = database.quoteDao().find(proposal.buyerId, proposal.requestId) ?: continue
            if (request.producerId != proposal.producerId || request.syncStatus != "SYNCED") continue
            val document = remote.document(proposal.id)
            val existing = known[proposal.id]
            if (existing != null) {
                val status = existing.getString("status")
                if (existing.getString("buyerId") != proposal.buyerId ||
                    existing.getString("producerId") != proposal.producerId ||
                    existing.getString("requestId") != proposal.requestId ||
                    existing.getLong("unitPriceCents") != proposal.unitPriceCents ||
                    existing.getLong("totalCents") != proposal.totalCents ||
                    existing.getString("validUntil") != proposal.validUntil) continue
                if (status != proposal.status) {
                    if (status != "PENDING" || proposal.status != "REJECTED") continue
                    document.update("status", proposal.status).await()
                }
            } else {
                if (proposal.producerId != uid || proposal.status != "PENDING") continue
                val expiry = LocalDate.parse(proposal.validUntil).plusDays(1)
                    .atStartOfDay(ZoneId.of("America/Lima")).toInstant()
                document.set(mapOf(
                    "id" to proposal.id, "requestId" to proposal.requestId, "buyerId" to proposal.buyerId,
                    "producerId" to proposal.producerId, "unitPriceCents" to proposal.unitPriceCents,
                    "totalCents" to proposal.totalCents, "estimatedDays" to proposal.estimatedDays,
                    "validUntil" to proposal.validUntil, "expiresAt" to Timestamp(Date.from(expiry)),
                    "status" to proposal.status,
                    "createdAt" to proposal.createdAt, "updatedAt" to proposal.updatedAt
                )).await()
            }
            database.withTransaction {
                if (dao.find(proposal.id, uid) == proposal) dao.upsert(proposal.copy(syncStatus = "SYNCED"))
            }
        }
        for (doc in participantDocuments("proposals", uid)) {
            if (auth.currentUser?.uid != uid) return
            val buyer = doc.getString("buyerId") ?: continue
            val producer = doc.getString("producerId") ?: continue
            val request = doc.getString("requestId") ?: continue
            val price = doc.getLong("unitPriceCents")?.takeIf { it > 0 } ?: continue
            val total = doc.getLong("totalCents")?.takeIf { it >= price } ?: continue
            val days = doc.getLong("estimatedDays")?.takeIf { it in 1..Int.MAX_VALUE } ?: continue
            val until = doc.getString("validUntil") ?: continue
            if (runCatching { java.time.LocalDate.parse(until) }.isFailure) continue
            val status = doc.getString("status")?.takeIf {
                it in setOf("PENDING", "REJECTED", "ACCEPTED", "EXPIRED")
            } ?: continue
            if (uid != buyer && uid != producer) continue
            database.withTransaction {
                val old = dao.find(doc.id, uid)
                val updated = doc.getLong("updatedAt") ?: 0
                if (old != null && (old.syncStatus != "SYNCED" || old.updatedAt > updated)) return@withTransaction
                dao.upsert(ProposalEntity(doc.id, request, buyer, producer, price, total,
                    days.toInt(), until, status, doc.getLong("createdAt") ?: updated, updated, "SYNCED"))
            }
        }
    }

    private suspend fun participantDocuments(path: String, uid: String): List<DocumentSnapshot> {
        val collection = firestore.collection(path)
        return (collection.whereEqualTo("buyerId", uid).get(Source.SERVER).await().documents +
            collection.whereEqualTo("producerId", uid).get(Source.SERVER).await().documents)
            .distinctBy { it.id }
    }

    private fun checkoutId() = "cart:" + UUID.randomUUID()
}
