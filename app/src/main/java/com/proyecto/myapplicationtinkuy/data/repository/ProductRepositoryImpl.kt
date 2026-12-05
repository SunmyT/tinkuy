package com.proyecto.myapplicationtinkuy.data.repository

import com.proyecto.myapplicationtinkuy.data.local.dao.CategoryDao
import com.proyecto.myapplicationtinkuy.data.local.dao.ProductDao
import com.proyecto.myapplicationtinkuy.data.local.entity.ProductEntity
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
    private val categoryDao: CategoryDao
) : ProductRepository {

    override fun observeAll(): Flow<List<ProductEntity>> = dao.observeAll()

    override fun observeActive(): Flow<List<ProductEntity>> = dao.observeActive()

    override fun observeCategories(): Flow<List<CatalogCategory>> =
        categoryDao.observeAll().map { items -> items.map { it.toCatalogCategory() } }

    override suspend fun getById(id: String): ProductEntity? = dao.getById(id)

    override suspend fun create(draft: ProductDraft): String {
        requireValid(draft)
        val id = UUID.randomUUID().toString()
        dao.upsert(draft.toEntity(id = id, isActive = true))
        return id
    }

    override suspend fun update(id: String, draft: ProductDraft) {
        requireValid(draft)
        val current = requireNotNull(dao.getById(id)) { "El producto no existe." }
        dao.upsert(draft.toEntity(id = id, isActive = current.isActive))
    }

    override suspend fun deactivate(id: String) {
        require(dao.setActive(id, false) > 0) { "El producto no existe." }
    }

    private fun requireValid(draft: ProductDraft) {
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
        if (dao.count() == 0) dao.upsertAll(seedProducts())
    }
}