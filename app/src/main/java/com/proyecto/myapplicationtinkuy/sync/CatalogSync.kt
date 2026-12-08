package com.proyecto.myapplicationtinkuy.sync

import androidx.room.withTransaction
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.proyecto.myapplicationtinkuy.data.auth.AuthRepository
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.local.entity.CategoryEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.ProductEntity
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

@Singleton
internal class CatalogSync @Inject constructor(
    private val database: AppDatabase,
    private val firestore: FirebaseFirestore,
    private val auth: AuthRepository
) : SyncParticipant {
    override suspend fun synchronize(uid: String) {
        val categories = firestore.collection("categories").get(Source.SERVER).await()
        if (!active(uid)) return
        database.withTransaction {
            if (!active(uid)) return@withTransaction
            val dao = database.categoryDao()
            val changed = categories.documents.mapNotNull { doc ->
                val name = doc.getString("name") ?: return@mapNotNull null
                val updated = doc.micros("updatedAt") ?: return@mapNotNull null
                if ((dao.getById(doc.id)?.updatedAt ?: Long.MIN_VALUE) > updated) return@mapNotNull null
                CategoryEntity(doc.id, name, doc.getString("description").orEmpty(),
                    doc.getBoolean("isActive") ?: true, updated)
            }
            dao.upsertAll(changed)
        }
        val collection = firestore.collection("products")
        val dao = database.productDao()
        for (initial in dao.pending(uid)) {
            if (!active(uid)) return
            val revision = initial.writeRevision ?: UUID.randomUUID().toString()
            val candidate = initial.copy(writeRevision = revision)
            val current = database.withTransaction {
                if (dao.getById(initial.id) != initial) return@withTransaction false
                if (candidate != initial) dao.upsert(candidate)
                true
            }
            if (!current) continue
            val document = collection.document(candidate.id)
            try {
                val uploaded = firestore.runTransaction { transaction ->
                    val remote = transaction.get(document)
                    if (remote.exists() && remote.getString("ownerId") != uid) return@runTransaction false
                    if (remote.exists() && remote.getString("writeRevision") == revision) return@runTransaction true
                    if (remote.exists() && (candidate.remoteUpdatedAt == null ||
                            candidate.remoteUpdatedAt != remote.micros("updatedAt"))) return@runTransaction false
                    if (!remote.exists() && candidate.remoteUpdatedAt != null) return@runTransaction false
                    val updates = mutableMapOf<String, Any>(
                        "id" to candidate.id, "ownerId" to uid, "name" to candidate.name,
                        "description" to candidate.description, "priceCents" to candidate.priceCents,
                        "unit" to candidate.unit, "imagePath" to candidate.imagePath,
                        "isActive" to candidate.isActive, "producer" to candidate.producer,
                        "region" to candidate.region, "updatedAt" to FieldValue.serverTimestamp(),
                        "writeRevision" to revision, "catalogVersion" to 1
                    )
                    val category = candidate.categoryId ?: return@runTransaction false
                    updates["categoryId"] = category
                    if (remote.exists()) transaction.update(document, updates)
                    else transaction.set(document, updates + ("stock" to candidate.stock))
                    true
                }.await()
                if (!uploaded) recordError(uid, candidate, "El producto cambió en otro dispositivo o falta su categoría.")
            } catch (e: FirebaseFirestoreException) {
                if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED &&
                    e.code != FirebaseFirestoreException.Code.INVALID_ARGUMENT) throw e
                recordError(uid, candidate, "Firestore rechazó el cambio del producto.")
            }
        }

        val snapshot = collection.get(Source.SERVER).await()
        if (!active(uid)) return
        database.withTransaction {
            if (!active(uid)) return@withTransaction
            for (doc in snapshot.documents) {
                val incoming = doc.toProduct() ?: continue
                val old = dao.getById(incoming.id)
                if (old != null) {
                    if (old.ownerId != incoming.ownerId) continue
                    if (old.remoteUpdatedAt != null && incoming.remoteUpdatedAt!! < old.remoteUpdatedAt) continue
                    if (old.syncStatus != "SYNCED" &&
                        (old.writeRevision == null || old.writeRevision != incoming.writeRevision)) continue
                }
                dao.upsert(incoming)
            }
        }
    }

    private fun active(uid: String) = auth.currentUser?.uid == uid

    private suspend fun recordError(uid: String, candidate: ProductEntity, message: String) {
        if (!active(uid)) return
        database.withTransaction {
            val dao = database.productDao()
            if (dao.getById(candidate.id) == candidate) dao.upsert(candidate.copy(lastSyncError = message))
        }
    }

    private fun DocumentSnapshot.toProduct(): ProductEntity? {
        val owner = (get("ownerId") as? String)?.takeIf { it.isNotBlank() && it != "unassigned" } ?: return null
        if (get("id") != id) return null
        val name = getString("name") ?: return null
        val stock = (get("stock") as? Long)?.takeIf { it in 0..Int.MAX_VALUE } ?: return null
        val price = (get("priceCents") as? Long)?.takeIf { it > 0 } ?: return null
        val updated = micros("updatedAt") ?: return null
        return ProductEntity(id, owner, getString("categoryId"), name, getString("description").orEmpty(),
            price, stock.toInt(), getString("unit").orEmpty(), getString("imagePath").orEmpty(),
            getBoolean("isActive") ?: false, getString("producer").orEmpty(), getString("region").orEmpty(),
            writeRevision = getString("writeRevision"), remoteUpdatedAt = updated)
    }
}

private fun DocumentSnapshot.micros(key: String): Long? = when (val value = get(key)) {
    is Timestamp -> value.seconds * 1_000_000 + value.nanoseconds / 1_000
    is Number -> if (value.toLong() in 946684800000000L..4102444800000000L &&
        value.toLong().toDouble() == value.toDouble()) value.toLong() else remoteMillis(value)?.times(1000)
    else -> null
}
