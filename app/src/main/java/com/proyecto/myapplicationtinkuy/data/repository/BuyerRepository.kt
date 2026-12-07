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
    fun observeProfile(ownerId: String): Flow<BuyerProfile?>
    suspend fun saveProfile(ownerId: String, profile: BuyerProfile)
    suspend fun createProfile(ownerId: String, profile: BuyerProfile)
    fun observeFavoriteIds(ownerId: String): Flow<Set<String>>
    suspend fun setFavorite(ownerId: String, productId: String, isFavorite: Boolean)
    fun observeDismissedProposalIds(ownerId: String): Flow<Set<String>>
    suspend fun dismissProposal(ownerId: String, proposalId: String)
}

internal class RoomBuyerRepository(
    private val dao: BuyerDao,
    private val scheduler: SyncScheduler? = null
) : BuyerRepository {
    override fun observeProfile(ownerId: String): Flow<BuyerProfile?> =
        dao.observeProfile(ownerId).map { entity ->
            entity?.toProfile()
        }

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
                createdAt = existing?.createdAt,
                updatedAt = existing?.updatedAt
            )
            if (existing != null && !nameChanged && edited.phone == existing.phone && edited.photoPath == existing.photoPath) {
                edited.copy(syncStatus = existing.syncStatus, revision = existing.revision)
            } else {
                edited.pending()
            }
        }
        scheduler?.enqueue(ownerId)
    }

    override suspend fun createProfile(ownerId: String, profile: BuyerProfile) =
        createProfile(ownerId, profile, enqueue = true)

    suspend fun createProfile(ownerId: String, profile: BuyerProfile, enqueue: Boolean) {
        require(ownerId.isNotBlank())
        dao.insertProfile(profile.normalized().toEntity(ownerId).pending())
        if (enqueue) scheduler?.enqueue(ownerId)
    }

    suspend fun syncCandidate(uid: String): BuyerProfileEntity? = dao.findProfile(uid)

    suspend fun prepareLegacyProfile(uid: String) {
        dao.changeProfile(uid) { current ->
            current?.takeIf { it.syncStatus == null }?.pending()
        }
    }

    suspend fun acknowledge(uid: String, revision: String) {
        dao.changeProfile(uid) { current ->
            current?.takeIf { it.revision == revision }
                ?.copy(syncStatus = SyncStatus.SYNCED.name, revision = null)
        }
    }

    suspend fun acceptRemote(remote: BuyerProfileEntity) {
        dao.changeProfile(remote.ownerId) { current ->
            val pending = current?.syncStatus != null && current.syncStatus != SyncStatus.SYNCED.name
            val newerLocal = (current?.updatedAt ?: Long.MIN_VALUE) > (remote.updatedAt ?: Long.MIN_VALUE)
            if (newerLocal || pending) {
                null
            } else {
                remote.copy(
                    department = current?.department.orEmpty(),
                    province = current?.province.orEmpty(),
                    district = current?.district.orEmpty(),
                    syncStatus = SyncStatus.SYNCED.name
                )
            }
        }
    }

    private fun BuyerProfileEntity.pending() = copy(
        syncStatus = if (createdAt == null) SyncStatus.PENDING_CREATE.name else SyncStatus.PENDING_UPDATE.name,
        revision = UUID.randomUUID().toString()
    )

    override fun observeFavoriteIds(ownerId: String): Flow<Set<String>> =
        dao.observeFavoriteIds(ownerId).map { it.toSet() }

    override suspend fun setFavorite(ownerId: String, productId: String, isFavorite: Boolean) {
        require(ownerId.isNotBlank() && productId.isNotBlank())
        if (isFavorite) {
            dao.addFavorite(FavoriteEntity(ownerId, productId))
        } else {
            dao.removeFavorite(ownerId, productId)
        }
    }

    override fun observeDismissedProposalIds(ownerId: String): Flow<Set<String>> =
        dao.observeDismissedProposalIds(ownerId).map { it.toSet() }

    override suspend fun dismissProposal(ownerId: String, proposalId: String) {
        require(ownerId.isNotBlank() && proposalId.isNotBlank())
        dao.dismissProposal(DismissedProposalEntity(ownerId, proposalId))
    }
}
