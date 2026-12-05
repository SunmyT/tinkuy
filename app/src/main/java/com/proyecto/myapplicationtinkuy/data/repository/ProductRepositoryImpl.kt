package com.proyecto.myapplicationtinkuy.data.repository

import com.proyecto.myapplicationtinkuy.data.local.dao.CategoryDao
import com.proyecto.myapplicationtinkuy.data.local.dao.ProductDao
import com.proyecto.myapplicationtinkuy.data.local.entity.ProductEntity
import com.proyecto.myapplicationtinkuy.data.mapper.seedCategories
import com.proyecto.myapplicationtinkuy.data.mapper.seedProducts
import com.proyecto.myapplicationtinkuy.data.mapper.toCatalogCategory
import com.proyecto.myapplicationtinkuy.model.catalog.CatalogCategory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ProductRepositoryImpl(
    private val dao: ProductDao,
    private val categoryDao: CategoryDao
) : ProductRepository {

    override fun observeAll(): Flow<List<ProductEntity>> = dao.observeAll()

    override fun observeCategories(): Flow<List<CatalogCategory>> =
        categoryDao.observeAll().map { items -> items.map { it.toCatalogCategory() } }

    override suspend fun getById(id: String): ProductEntity? = dao.getById(id)

    // Carga los 5 productos del enum solo si la tabla está vacía
    override suspend fun seedIfEmpty() {
        if (categoryDao.count() == 0) categoryDao.upsertAll(seedCategories())
        if (dao.count() == 0) dao.upsertAll(seedProducts())
    }
}