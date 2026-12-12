package com.proyecto.myapplicationtinkuy.data.repository

import com.proyecto.myapplicationtinkuy.data.local.dao.BuyerDao
import com.proyecto.myapplicationtinkuy.data.local.entity.DismissedProposalEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.FavoriteEntity
import com.proyecto.myapplicationtinkuy.model.buyer.BuyerProfile
import com.proyecto.myapplicationtinkuy.sync.SyncStatus
import com.proyecto.myapplicationtinkuy.sync.SyncScheduler
import com.proyecto.myapplicationtinkuy.data.local.entity.BuyerProfileEntity
import java.util.UUID
import com.proyecto.myapplicationtinkuy.data.mapper.toEntity
import com.proyecto.myapplicationtinkuy.data.mapper.toProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal interface BuyerRepository {
    // Observa los datos del perfil guardado para la cuenta indicada.
    fun observeProfile(ownerId: String): Flow<BuyerProfile?>
    // Guarda los datos editados del perfil y prepara su sincronización.
    suspend fun saveProfile(ownerId: String, profile: BuyerProfile)
    // Guarda el perfil inicial de la cuenta y prepara su envío a Firebase.
    suspend fun createProfile(ownerId: String, profile: BuyerProfile)
    // Observa los identificadores que la cuenta guardó como favoritos.
    fun observeFavoriteIds(ownerId: String): Flow<Set<String>>
    // Agrega o quita el producto de los favoritos de la cuenta actual.
    suspend fun setFavorite(ownerId: String, productId: String, isFavorite: Boolean)
    // Observa las propuestas que la cuenta decidió quitar de su lista.
    fun observeDismissedProposalIds(ownerId: String): Flow<Set<String>>
    // Guarda que la cuenta descartó una propuesta de su lista.
    suspend fun dismissProposal(ownerId: String, proposalId: String)
}

internal class RoomBuyerRepository(
    private val dao: BuyerDao,
    private val scheduler: SyncScheduler? = null
) : BuyerRepository {
    // Observa los datos del perfil guardado para la cuenta indicada.
    override fun observeProfile(ownerId: String): Flow<BuyerProfile?> =
        dao.observeProfile(ownerId).map { entity ->
            entity?.toProfile()
        }

    // Guarda los datos editados del perfil y prepara su sincronización.
    override suspend fun saveProfile(ownerId: String, profile: BuyerProfile) {
        require(ownerId.isNotBlank())
        val normalized = profile.normalized()
        normalized.validationMessage()?.let { throw IllegalArgumentException(it) }
        dao.changeProfile(ownerId) { existing ->
            val nameChanged = existing != null && normalized.name != existing.name
            val edited = normalized.toEntity(ownerId).copy(
                names = if (nameChanged) normalized.name else existing?.names ?: normalized.names,
                surnames = if (nameChanged) "" else existing?.surnames ?: normalized.surnames,
                email = existing?.email ?: normalized.email,
                photoPath = normalized.photoPath ?: existing?.photoPath,
                department = normalized.department.ifBlank { existing?.department.orEmpty() },
                province = normalized.province.ifBlank { existing?.province.orEmpty() },
                district = normalized.district.ifBlank { existing?.district.orEmpty() },
                createdAt = existing?.createdAt,
                updatedAt = existing?.updatedAt
            )
            if (existing != null && !nameChanged && edited.phone == existing.phone && edited.photoPath == existing.photoPath &&
                edited.department == existing.department && edited.province == existing.province && edited.district == existing.district) {
                edited.copy(syncStatus = existing.syncStatus, revision = existing.revision)
            } else {
                edited.pending()
            }
        }
        scheduler?.enqueue(ownerId)
    }

    // Guarda el perfil inicial de la cuenta y prepara su envío a Firebase.
    override suspend fun createProfile(ownerId: String, profile: BuyerProfile) =
        createProfile(ownerId, profile, enqueue = true)

    // Guarda el perfil inicial de la cuenta y prepara su envío a Firebase.
    suspend fun createProfile(ownerId: String, profile: BuyerProfile, enqueue: Boolean) {
        require(ownerId.isNotBlank())
        dao.insertProfile(profile.normalized().toEntity(ownerId).pending())
        if (enqueue) scheduler?.enqueue(ownerId)
    }

    // Obtiene la revisión del perfil local que se debe comparar o enviar al servidor.
    suspend fun syncCandidate(uid: String): BuyerProfileEntity? = dao.findProfile(uid)

    // Prepara los perfiles antiguos antes de intentar su sincronización.
    suspend fun prepareLegacyProfile(uid: String) {
        dao.changeProfile(uid) { current ->
            current?.takeIf { it.syncStatus == null }?.pending()
        }
    }

    // Marca como sincronizada solo la revisión del perfil que confirmó el servidor.
    suspend fun acknowledge(uid: String, revision: String) {
        dao.changeProfile(uid) { current ->
            current?.takeIf { it.revision == revision }
                ?.copy(syncStatus = SyncStatus.SYNCED.name, revision = null)
        }
    }

    // Incorpora el perfil remoto si no hay una edición local pendiente o más reciente.
    suspend fun acceptRemote(remote: BuyerProfileEntity) {
        dao.changeProfile(remote.ownerId) { current ->
            val pending = current?.syncStatus != null && current.syncStatus != SyncStatus.SYNCED.name
            val newerLocal = (current?.updatedAt ?: Long.MIN_VALUE) > (remote.updatedAt ?: Long.MIN_VALUE)
            if (newerLocal || pending) {
                null
            } else {
                remote.copy(
                    department = remote.department.ifBlank { current?.department.orEmpty() },
                    province = remote.province.ifBlank { current?.province.orEmpty() },
                    district = remote.district.ifBlank { current?.district.orEmpty() },
                    syncStatus = SyncStatus.SYNCED.name
                )
            }
        }
    }

    // Marca el perfil para enviar su creación o edición en la próxima sincronización.
    private fun BuyerProfileEntity.pending() = copy(
        syncStatus = if (createdAt == null) SyncStatus.PENDING_CREATE.name else SyncStatus.PENDING_UPDATE.name,
        revision = UUID.randomUUID().toString()
    )

    // Observa los identificadores que la cuenta guardó como favoritos.
    override fun observeFavoriteIds(ownerId: String): Flow<Set<String>> =
        dao.observeFavoriteIds(ownerId).map { it.toSet() }

    // Agrega o quita el producto de los favoritos de la cuenta actual.
    override suspend fun setFavorite(ownerId: String, productId: String, isFavorite: Boolean) {
        require(ownerId.isNotBlank() && productId.isNotBlank())
        if (isFavorite) {
            dao.addFavorite(FavoriteEntity(ownerId, productId))
        } else {
            dao.removeFavorite(ownerId, productId)
        }
    }

    // Observa las propuestas que la cuenta decidió quitar de su lista.
    override fun observeDismissedProposalIds(ownerId: String): Flow<Set<String>> =
        dao.observeDismissedProposalIds(ownerId).map { it.toSet() }

    // Guarda que la cuenta descartó una propuesta de su lista.
    override suspend fun dismissProposal(ownerId: String, proposalId: String) {
        require(ownerId.isNotBlank() && proposalId.isNotBlank())
        dao.dismissProposal(DismissedProposalEntity(ownerId, proposalId))
    }
}
