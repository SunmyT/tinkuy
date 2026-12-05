package com.proyecto.myapplicationtinkuy.data.repository

import com.proyecto.myapplicationtinkuy.data.local.entity.ProductEntity
import com.proyecto.myapplicationtinkuy.model.catalog.CatalogCategory
import kotlinx.coroutines.flow.Flow

interface ProductRepository {
    fun observeAll(): Flow<List<ProductEntity>>
    fun observeCategories(): Flow<List<CatalogCategory>>
    suspend fun getById(id: String): ProductEntity?
    suspend fun seedIfEmpty()
}