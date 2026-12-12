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
    private val auth: AuthRepository,
    private val publicProducers: com.proyecto.myapplicationtinkuy.data.remote.PublicProducersRemote
) : SyncParticipant {
    // Envía los cambios pendientes y recupera los datos remotos de la cuenta indicada.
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
                    if (remote.exists() && (remote.getString("ownerId") != uid || remote.get("retired") == true)) return@runTransaction false
                    if (remote.exists() && remote.getString("writeRevision") == revision) return@runTransaction true
                    if (remote.exists() && (candidate.remoteUpdatedAt == null ||
                            candidate.remoteUpdatedAt != remote.micros("updatedAt"))) return@runTransaction false
                    if (!remote.exists() && candidate.remoteUpdatedAt != null) return@runTransaction false
                    val updates = mutableMapOf<String, Any>(
                        "id" to candidate.id, "ownerId" to uid, "name" to candidate.name,
                        "description" to candidate.description, "priceCents" to candidate.priceCents,
                        "unit" to candidate.unit, "imagePath" to candidate.imagePath,
                        "isActive" to candidate.isActive,
                        "updatedAt" to FieldValue.serverTimestamp(),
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
        val remoteIds = snapshot.documents.mapTo(hashSetOf()) { it.id }
        if (!active(uid)) return
        database.withTransaction {
            if (!active(uid)) return@withTransaction
            for (id in dao.cachedRemoteIds()) {
                if (id !in remoteIds) dao.markRemovedFromCatalog(id)
            }
            for (doc in snapshot.documents) {
                val old = dao.getById(doc.id)
                if (doc.get("retired") == true && old != null && old.ownerId == doc.get("ownerId")) {
                    dao.upsert(old.copy(isActive = false, syncStatus = "RETIRED", lastSyncError = null,
                        remoteUpdatedAt = doc.micros("updatedAt") ?: old.remoteUpdatedAt))
                    continue
                }
                val incoming = doc.toProduct() ?: continue
                if (old != null) {
                    if (old.ownerId != incoming.ownerId) continue
                    if (old.remoteUpdatedAt != null && incoming.remoteUpdatedAt!! < old.remoteUpdatedAt) continue
                    // Solo reemplaza un cambio pendiente si Firestore devuelve la misma revisión o retira el producto.
                    if (incoming.syncStatus != "RETIRED" && old.syncStatus !in setOf("SYNCED", "RETIRED") &&
                        (old.writeRevision == null || old.writeRevision != incoming.writeRevision)) continue
                }
                dao.upsert(incoming)
            }
        }
        val ownProducts = snapshot.documents.filter { it.get("ownerId") == uid && it.get("isActive") == true && it.get("retired") != true }
        val witness = ownProducts.minByOrNull { it.id }
        val profile = database.buyerDao().findProfile(uid)
        if (witness != null && profile?.syncStatus == "SYNCED" && active(uid)) {
            try {
                publicProducers.publish(profile, profile.name, witness.id)
            } catch (e: FirebaseFirestoreException) {
                // Si Firestore rechaza el perfil público, el resto del catálogo ya quedó sincronizado.
                if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw e
            }
        }
    }

    // Comprueba que la cuenta autenticada sigue siendo la indicada.
    private fun active(uid: String) = auth.currentUser?.uid == uid

    // Guarda el error de sincronización en la revisión local correspondiente.
    private suspend fun recordError(uid: String, candidate: ProductEntity, message: String) {
        if (!active(uid)) return
        database.withTransaction {
            val dao = database.productDao()
            if (dao.getById(candidate.id) == candidate) dao.upsert(candidate.copy(lastSyncError = message))
        }
    }

    // Convierte un documento de catálogo en un producto local validando los campos necesarios.
    private fun DocumentSnapshot.toProduct(): ProductEntity? {
        val owner = (get("ownerId") as? String)?.takeIf { it.isNotBlank() && it != "unassigned" } ?: return null
        if (get("id") != id) return null
        val name = getString("name") ?: return null
        val stock = (get("stock") as? Long)?.takeIf { it in 0..Int.MAX_VALUE } ?: return null
        val price = (get("priceCents") as? Long)?.takeIf { it > 0 } ?: return null
        val updated = micros("updatedAt") ?: return null
        val retired = get("retired") == true
        return ProductEntity(id, owner, getString("categoryId"), name, getString("description").orEmpty(),
            price, stock.toInt(), getString("unit").orEmpty(), getString("imagePath").orEmpty(),
            !retired && getBoolean("isActive") == true,
            syncStatus = if (retired) "RETIRED" else "SYNCED",
            writeRevision = getString("writeRevision"), remoteUpdatedAt = updated)
    }
}

// Convierte una fecha de Firestore a microsegundos para comparar versiones.
private fun DocumentSnapshot.micros(key: String): Long? = when (val value = get(key)) {
    is Timestamp -> value.seconds * 1_000_000 + value.nanoseconds / 1_000
    is Number -> if (value.toLong() in 946684800000000L..4102444800000000L &&
        value.toLong().toDouble() == value.toDouble()) value.toLong() else remoteMillis(value)?.times(1000)
    else -> null
}
