package com.proyecto.myapplicationtinkuy.data.repository

import com.proyecto.myapplicationtinkuy.data.local.dao.BuyerDao
import com.proyecto.myapplicationtinkuy.data.local.entity.BuyerProfileEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.DismissedProposalEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.FavoriteEntity
import com.proyecto.myapplicationtinkuy.model.buyer.BuyerProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal interface BuyerRepository {
    fun observeProfile(ownerId: String): Flow<BuyerProfile?>
    suspend fun saveProfile(ownerId: String, profile: BuyerProfile)
    fun observeFavoriteIds(ownerId: String): Flow<Set<String>>
    suspend fun setFavorite(ownerId: String, productId: String, isFavorite: Boolean)
    fun observeDismissedProposalIds(ownerId: String): Flow<Set<String>>
    suspend fun dismissProposal(ownerId: String, proposalId: String)
}

internal class RoomBuyerRepository(private val dao: BuyerDao) : BuyerRepository {
    override fun observeProfile(ownerId: String): Flow<BuyerProfile?> =
        dao.observeProfile(ownerId).map { entity ->
            entity?.let { BuyerProfile(it.name, it.phone, it.department, it.province, it.district) }
        }

    override suspend fun saveProfile(ownerId: String, profile: BuyerProfile) {
        require(ownerId.isNotBlank())
        val normalized = profile.normalized()
        normalized.validationMessage()?.let { throw IllegalArgumentException(it) }
        dao.saveProfile(BuyerProfileEntity(
            ownerId = ownerId,
            name = normalized.name,
            phone = normalized.phone,
            department = normalized.department,
            province = normalized.province,
            district = normalized.district
        ))
    }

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
