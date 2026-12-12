package com.proyecto.myapplicationtinkuy.sync

import com.proyecto.myapplicationtinkuy.model.quote.MAX_PROPOSAL_CENTS

import androidx.room.withTransaction
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.Source
import com.google.firebase.Timestamp
import com.proyecto.myapplicationtinkuy.BuildConfig
import com.proyecto.myapplicationtinkuy.data.mapper.UNASSIGNED_OWNER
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
internal class CartAndQuoteSync @Inject constructor(
    private val database: AppDatabase,
    private val firestore: FirebaseFirestore,
    private val auth: AuthRepository
) : SyncParticipant {
    private val mutex = Mutex()

    // Envía los cambios pendientes y recupera los datos remotos de la cuenta indicada.
    override suspend fun synchronize(uid: String): Unit = mutex.withLock {
        if (auth.currentUser?.uid != uid) return@withLock
        var permanent: FirebaseFirestoreException? = null
        val domains = listOf<suspend (String) -> Unit>(::syncCart, ::syncQuotes, ::syncProposals)
        for (sync in domains) {
            if (auth.currentUser?.uid != uid) return@withLock
            try {
                sync(uid)
            } catch (e: FirebaseFirestoreException) {
                if (e.code !in setOf(FirebaseFirestoreException.Code.PERMISSION_DENIED,
                        FirebaseFirestoreException.Code.INVALID_ARGUMENT)) throw e
                permanent = e
            }
        }
        permanent?.let { throw it }
    }

    // Envía los cambios del carrito y recupera sus líneas para la cuenta activa.
    private suspend fun syncCart(uid: String) {
        val dao = database.cartDao()
        val remote = firestore.collection("users").document(uid).collection("cartItems")
        for (item in dao.findByOwner(uid)?.items.orEmpty()) {
            if (auth.currentUser?.uid != uid) return
            if (item.syncStatus != "PENDING_DELETE") {
                val product = database.productDao().getById(item.productId)
                if (product == null || product.ownerId.isBlank() || product.ownerId == UNASSIGNED_OWNER ||
                    product.syncStatus == "RETIRED") continue
            }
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
            val updated = remoteMillis(doc.get("updatedAt")) ?: return@mapNotNull null
            CartItemEntity(uid, product, quantity.toInt(), doc.id, updated, "SYNCED")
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
                val old = local[product]
                val winner = remoteItems.maxWith(compareBy({ it.updatedAt }, { it.id }))
                val item = winner.copy(checkoutRejection = old?.checkoutRejection?.takeIf {
                    old.id == winner.id && old.updatedAt == winner.updatedAt
                })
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
                if (current?.copy(checkoutRejection = null) != winner) continue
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

    // Publica solicitudes pendientes y recupera las solicitudes de los participantes.
    private suspend fun syncQuotes(uid: String) {
        val dao = database.quoteDao()
        val remote = firestore.collection("quoteRequests")
        val known = participantDocuments("quoteRequests", uid).associateBy { it.id }
        for (quote in dao.pending(uid)) {
            if (auth.currentUser?.uid != uid) return
            val document = remote.document(quote.requestId)
            val existing = known[quote.requestId]
            if (existing == null) {
                try {
                    document.set(mapOf(
                    "id" to quote.requestId, "buyerId" to uid, "producerId" to quote.producerId,
                    "productId" to quote.productId, "quantity" to quote.quantity, "details" to quote.note,
                    "status" to quote.status, "createdAt" to quote.createdAtMillis, "updatedAt" to quote.updatedAt,
                    "activeProposalId" to null
                    )).await()
                } catch (e: FirebaseFirestoreException) {
                    if (e.code !in setOf(FirebaseFirestoreException.Code.PERMISSION_DENIED,
                            FirebaseFirestoreException.Code.INVALID_ARGUMENT)) throw e
                    if (auth.currentUser?.uid != uid) return
                    val available = runCatching {
                        firestore.collection("products").document(quote.productId).get(Source.SERVER).await()
                            .getLong("stock")
                    }.getOrNull()
                    rejectUnpublishedQuote(uid, quote, available != null && available < quote.quantity)
                    continue
                }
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
            val created = remoteMillis(doc.get("createdAt")) ?: continue
            val updated = remoteMillis(doc.get("updatedAt")) ?: continue
            database.withTransaction {
                if (auth.currentUser?.uid != uid) return@withTransaction
                val old = dao.find(buyer, doc.id)
                if (old != null && (old.syncStatus != "SYNCED" || old.updatedAt > updated)) return@withTransaction
                val product = database.productDao().getById(productId)
                dao.upsert(QuoteEntity(
                    buyer, doc.id, productId, old?.title ?: product?.name ?: productId,
                    old?.producer.orEmpty(), quantity.toInt(),
                    doc.getString("details").orEmpty(), created,
                    producer, status, updated, "SYNCED"
                ))
            }
        }
    }

    // Marca la solicitud rechazada por el servidor y conserva el motivo de stock si corresponde.
    private suspend fun rejectUnpublishedQuote(uid: String, quote: QuoteEntity, insufficientStock: Boolean) {
        database.withTransaction {
            if (auth.currentUser?.uid == uid && database.quoteDao().find(uid, quote.requestId) == quote) {
                database.quoteDao().upsert(quote.copy(status = "REJECTED",
                    syncStatus = if (insufficientStock) "CREATE_REJECTED_STOCK" else "CREATE_REJECTED"))
            }
        }
    }

    // Sincroniza propuestas y recupera las decisiones que ya fueron confirmadas en Firestore.
    private suspend fun syncProposals(uid: String) {
        val dao = database.proposalDao()
        val remote = firestore.collection("proposals")
        val known = participantDocuments("proposals", uid).associateBy { it.id }
        for (proposal in dao.pending(uid)) {
            if (auth.currentUser?.uid != uid) return
            // Mantiene la aceptación en Room hasta que el servidor valide la propuesta y cree el pedido.
            if (proposal.status == "ACCEPTED") {
                recoverUnconfirmedAcceptance(uid, proposal, known[proposal.id])
                continue
            }
            if (proposal.id.startsWith("sample-")) continue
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
                    existing.get("originalUnitPriceCents") != proposal.originalUnitPriceCents ||
                    existing.getLong("totalCents") != proposal.totalCents ||
                    existing.getLong("estimatedDays") != proposal.estimatedDays.toLong() ||
                    existing.getString("validUntil") != proposal.validUntil ||
                    existing.getString("details") != proposal.details) {
                    if (proposal.syncStatus == "PENDING_CREATE") {
                        recordProposalCreationFailure(uid, proposal, "El identificador de envío ya corresponde a otra propuesta.")
                    }
                    continue
                }
                if (status == "PENDING" && proposal.status == "REJECTED") {
                    try {
                        document.update("status", proposal.status).await()
                    } catch (e: FirebaseFirestoreException) {
                        if (auth.currentUser?.uid != uid) return
                        if (e.code !in setOf(FirebaseFirestoreException.Code.PERMISSION_DENIED,
                                FirebaseFirestoreException.Code.INVALID_ARGUMENT)) throw e
                        // Recupera del servidor el estado de la propuesta si cambió o perdió vigencia.
                    }
                }
            } else {
                if (proposal.producerId != uid || proposal.status != "PENDING") continue
                val error = try {
                    createProposal(proposal, uid)
                } catch (e: FirebaseFirestoreException) {
                    if (auth.currentUser?.uid != uid) return
                    if (e.code !in setOf(FirebaseFirestoreException.Code.PERMISSION_DENIED,
                            FirebaseFirestoreException.Code.INVALID_ARGUMENT)) throw e
                    "Firestore rechazó el envío. Revisa la solicitud antes de volver a enviarlo."
                }
                if (error != null) {
                    recordProposalCreationFailure(uid, proposal, error)
                    continue
                }
            }
            database.withTransaction {
                if (dao.find(proposal.id, uid) == proposal) dao.upsert(proposal.copy(syncStatus = "SYNCED"))
            }
        }
        val requests = participantDocuments("quoteRequests", uid).associateBy { it.id }
        for (doc in participantDocuments("proposals", uid)) {
            if (auth.currentUser?.uid != uid) return
            val buyer = doc.getString("buyerId") ?: continue
            val producer = doc.getString("producerId") ?: continue
            val request = doc.getString("requestId") ?: continue
            val price = doc.getLong("unitPriceCents")?.takeIf { it > 0 } ?: continue
            val total = doc.getLong("totalCents")?.takeIf { it >= price } ?: continue
            val days = doc.getLong("estimatedDays")?.takeIf { it in 1..Int.MAX_VALUE } ?: continue
            val until = doc.getString("validUntil") ?: continue
            val expiry = runCatching {
                LocalDate.parse(until).plusDays(1).atStartOfDay(ZoneId.of("America/Lima")).toInstant()
            }.getOrNull() ?: continue
            val status = doc.getString("status")?.takeIf {
                it in setOf("PENDING", "REJECTED", "ACCEPTED", "EXPIRED", "REPLACED")
            } ?: continue
            if (uid != buyer && uid != producer) continue
            val created = remoteMillis(doc.get("createdAt")) ?: continue
            val updated = remoteMillis(doc.get("updatedAt")) ?: continue
            database.withTransaction {
                if (auth.currentUser?.uid != uid) return@withTransaction
                val old = dao.find(doc.id, uid)
                if (old != null && (old.syncStatus !in setOf("SYNCED", "REMOTE_HISTORY") || old.updatedAt > updated)) return@withTransaction
                val expiryVerified = (doc.get("expiresAt") as? Timestamp)?.let {
                    it.seconds == expiry.epochSecond && it.nanoseconds == 0
                } ?: false
                val historical = !expiryVerified ||
                    (status == "PENDING" && requests[request]?.getString("activeProposalId") != doc.id)
                dao.upsert(ProposalEntity(doc.id, request, buyer, producer, price, total,
                    days.toInt(), until, status, created, updated, if (historical) "REMOTE_HISTORY" else "SYNCED",
                    if (historical) "Propuesta histórica o fuera del vínculo activo." else null,
                    doc.getString("details"),
                    (doc.get("originalUnitPriceCents") as? Long)?.takeIf { it in 1..MAX_PROPOSAL_CENTS }))
            }
        }
    }

    // Recupera el estado local cuando no se confirmó el pedido de una propuesta.
    private suspend fun recoverUnconfirmedAcceptance(
        uid: String, proposal: ProposalEntity, remoteProposal: DocumentSnapshot?
    ) {
        if (proposal.buyerId != uid || proposal.syncStatus != "PENDING_UPDATE" || remoteProposal == null ||
            remoteProposal.getString("status") != "PENDING" ||
            remoteProposal.getString("buyerId") != uid ||
            remoteProposal.getString("producerId") != proposal.producerId ||
            remoteProposal.getString("requestId") != proposal.requestId) return
        val localOrder = database.orderDao().findBySource(uid, "PROPOSAL", proposal.id)
        if (localOrder != null || auth.currentUser?.uid != uid) return
        val request = firestore.collection("quoteRequests").document(proposal.requestId).get(Source.SERVER).await()
        if (!request.exists() || request.getString("buyerId") != uid ||
            request.getString("producerId") != proposal.producerId ||
            request.getString("activeProposalId") != proposal.id || request.getString("status") != "PROPOSED") return
        val operation = firestore.collection("users").document(uid).collection("orderOperations")
            .document("PROPOSAL_${proposal.id}").get(Source.SERVER).await()
        if (operation.exists() || auth.currentUser?.uid != uid) return
        restoreUnconfirmedProposalAcceptance(database, uid, proposal, "No se confirmó la aceptación en Firebase. Puedes volver a intentarlo.")
    }

    // Registra el fallo al publicar una propuesta para que pueda revisarse o reintentarse.
    private suspend fun recordProposalCreationFailure(uid: String, proposal: ProposalEntity, message: String) {
        val dao = database.proposalDao()
        database.withTransaction {
            if (auth.currentUser?.uid == uid && dao.find(proposal.id, uid) == proposal) {
                dao.upsert(proposal.copy(syncStatus = "CREATE_REJECTED", lastSyncError = message))
            }
        }
    }

    // Prepara y guarda una propuesta para la solicitud indicada.
    private suspend fun createProposal(proposal: ProposalEntity, uid: String): String? {
        val expiry = LocalDate.parse(proposal.validUntil).plusDays(1)
            .atStartOfDay(ZoneId.of("America/Lima")).toInstant()
        val data = mutableMapOf<String, Any>(
            "id" to proposal.id, "requestId" to proposal.requestId, "buyerId" to proposal.buyerId,
            "producerId" to proposal.producerId, "unitPriceCents" to proposal.unitPriceCents,
            "totalCents" to proposal.totalCents, "estimatedDays" to proposal.estimatedDays,
            "validUntil" to proposal.validUntil, "expiresAt" to Timestamp(Date.from(expiry)),
            "status" to proposal.status, "createdAt" to proposal.createdAt, "updatedAt" to proposal.updatedAt
        )
        proposal.details?.let { data["details"] = it }
        proposal.originalUnitPriceCents?.let { data["originalUnitPriceCents"] = it }
        val request = firestore.collection("quoteRequests").document(proposal.requestId)
        val offers = firestore.collection("proposals")
        return firestore.runTransaction<String?> { transaction ->
            check(auth.currentUser?.uid == uid)
            val related = transaction.get(request)
            if (related.getString("producerId") != uid || related.getString("buyerId") != proposal.buyerId) {
                return@runTransaction "La solicitud ya no está disponible."
            }
            if (!related.contains("activeProposalId")) {
                return@runTransaction "La solicitud antigua requiere revisar sus propuestas antes de responder."
            }
            val active = related.getString("activeProposalId")
            if (active == proposal.id) {
                val committed = transaction.get(offers.document(active))
                val matches = committed.getString("requestId") == proposal.requestId &&
                    committed.getString("producerId") == uid &&
                    committed.getLong("unitPriceCents") == proposal.unitPriceCents &&
                    committed.get("originalUnitPriceCents") == proposal.originalUnitPriceCents &&
                    committed.getLong("totalCents") == proposal.totalCents &&
                    committed.getLong("estimatedDays") == proposal.estimatedDays.toLong() &&
                    committed.getString("validUntil") == proposal.validUntil &&
                    committed.getString("details") == proposal.details
                return@runTransaction if (matches) null else "El identificador de envío ya corresponde a otra propuesta."
            }
            if (related.getString("status") !in setOf("PENDING", "PROPOSED")) {
                return@runTransaction "La solicitud ya está cerrada."
            }
            if (active != null) {
                val previous = transaction.get(offers.document(active))
                val status = previous.getString("status")
                // Usa la hora del servidor para comprobar si una propuesta sigue vigente.
                if (status !in setOf("PENDING", "REJECTED", "EXPIRED", "REPLACED")) {
                    return@runTransaction "Otro envío ya respondió esta solicitud."
                }
            }
            val original = proposal.originalUnitPriceCents
                ?: return@runTransaction "Este borrador no conserva el precio original. Prepara una nueva propuesta."
            val productId = related.getString("productId")
                ?: return@runTransaction "La solicitud ya no tiene un producto válido."
            val product = transaction.get(firestore.collection("products").document(productId))
            if (product.getString("ownerId") != uid || product.getBoolean("isActive") != true) {
                return@runTransaction "El producto ya no está disponible."
            }
            val available = product.getLong("stock")
                ?: return@runTransaction "El producto no tiene stock verificable."
            val requested = related.getLong("quantity") ?: 0L
            if (available < requested) return@runTransaction "Stock insuficiente. Disponible: $available."
            if (product.get("priceCents") != original) {
                return@runTransaction "Cambió el precio del producto. Revisa el precio original y vuelve a preparar la propuesta."
            }
            transaction.set(offers.document(proposal.id), data)
            transaction.update(request, mapOf("activeProposalId" to proposal.id, "status" to "PROPOSED"))
            null
        }.await()
    }

    // Consulta en Firestore solo los documentos donde participa la cuenta actual.
    private suspend fun participantDocuments(path: String, uid: String): List<DocumentSnapshot> {
        val collection = firestore.collection(path)
        return (collection.whereEqualTo("buyerId", uid).get(Source.SERVER).await().documents +
            collection.whereEqualTo("producerId", uid).get(Source.SERVER).await().documents)
            .distinctBy { it.id }
    }

    // Genera el identificador que permite reconocer un reintento del carrito.
    private fun checkoutId() = "cart:" + UUID.randomUUID()
}
