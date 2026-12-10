package com.proyecto.myapplicationtinkuy.data.repository

import com.proyecto.myapplicationtinkuy.data.local.dao.CategoryDao
import com.proyecto.myapplicationtinkuy.data.local.dao.ProductDao
import com.proyecto.myapplicationtinkuy.BuildConfig
import com.proyecto.myapplicationtinkuy.data.local.entity.ProductEntity
import com.proyecto.myapplicationtinkuy.data.mapper.UNASSIGNED_OWNER
import com.proyecto.myapplicationtinkuy.data.mapper.seedCategories
import com.proyecto.myapplicationtinkuy.data.mapper.seedProducts
import com.proyecto.myapplicationtinkuy.data.mapper.toCatalogCategory
import com.proyecto.myapplicationtinkuy.model.catalog.CatalogCategory
import com.proyecto.myapplicationtinkuy.model.catalog.ProductDraft
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class ProductRepositoryImpl(
    private val dao: ProductDao,
    private val categoryDao: CategoryDao,
    private val schedule: (String) -> Unit = {},
    private val seedSampleProducts: Boolean = !BuildConfig.COMMERCIAL_SYNC_ENABLED
) : ProductRepository {

    override fun observeAll(): Flow<List<ProductEntity>> = dao.observeAll()

    override fun observeActive(): Flow<List<ProductEntity>> = dao.observeActive().map { products ->
        if (BuildConfig.COMMERCIAL_SYNC_ENABLED) products.filter { it.ownerId != UNASSIGNED_OWNER }
        else products
    }

    override fun observeCategories(): Flow<List<CatalogCategory>> =
        categoryDao.observeAll().map { items -> items.map { it.toCatalogCategory() } }

    override suspend fun getById(id: String): ProductEntity? = dao.getById(id)

    override suspend fun create(draft: ProductDraft): String {
        requireValid(draft)
        val id = UUID.randomUUID().toString()
        dao.upsert(draft.toEntity(id = id, isActive = true).copy(
            syncStatus = "PENDING_CREATE", writeRevision = UUID.randomUUID().toString()
        ))
        schedule(draft.ownerId)
        return id
    }

    override suspend fun update(id: String, draft: ProductDraft) {
        requireValid(draft)
        val current = requireNotNull(dao.getById(id)) { "El producto no existe." }
        require(current.ownerId == draft.ownerId) { "Solo el propietario puede editar el producto." }
        require(dao.editOwned(id, draft.ownerId, draft.name.trim(), draft.description.trim(), draft.categoryId,
            draft.priceCents, draft.stock, draft.unit.trim(), draft.imagePath, draft.producer, draft.region,
            UUID.randomUUID().toString()) == 1)
        schedule(draft.ownerId)
    }

    override suspend fun setActive(id: String, ownerId: String, active: Boolean) {
        val current = requireNotNull(dao.getById(id)) { "El producto no existe." }
        require(ownerId.isNotBlank() && ownerId != UNASSIGNED_OWNER && current.ownerId == ownerId) {
            "Solo el propietario puede cambiar la visibilidad del producto."
        }
        if (current.isActive == active) return
        require(dao.setActiveOwned(id, ownerId, active, UUID.randomUUID().toString()) == 1)
        schedule(ownerId)
    }

    private fun requireValid(draft: ProductDraft) {
        require(draft.ownerId != UNASSIGNED_OWNER)
        draft.validationError()?.let { throw IllegalArgumentException(it) }
    }

    private fun ProductDraft.toEntity(id: String, isActive: Boolean) = ProductEntity(
        id = id,
        ownerId = ownerId,
        categoryId = categoryId,
        name = name.trim(),
        description = description.trim(),
        priceCents = priceCents,
        stock = stock,
        unit = unit.trim(),
        imagePath = imagePath,
        isActive = isActive,
        producer = producer,
        region = region
    )

    // Carga los 5 productos del enum solo si la tabla está vacía
    override suspend fun seedIfEmpty() {
        if (categoryDao.count() == 0) categoryDao.upsertAll(seedCategories())
        if (seedSampleProducts && dao.count() == 0) dao.upsertAll(seedProducts())
    }
}
