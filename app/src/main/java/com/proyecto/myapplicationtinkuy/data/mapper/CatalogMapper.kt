package com.proyecto.myapplicationtinkuy.data.mapper

import com.proyecto.myapplicationtinkuy.data.local.entity.CategoryEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.ProductEntity
import com.proyecto.myapplicationtinkuy.model.catalog.CatalogCategory
import com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct

// Convierte un producto local en el modelo que usan las pantallas del catálogo.
internal fun ProductEntity.toCatalogProduct() = CatalogProduct(
    id = id,
    ownerId = ownerId,
    categoryId = categoryId,
    name = name,
    description = description,
    priceCents = priceCents,
    stock = stock,
    unit = unit,
    imagePath = imagePath,
    isActive = isActive,
    producer = "",
    syncStatus = syncStatus,
    lastSyncError = lastSyncError
)

// Convierte una categoría local en el modelo que muestra el catálogo.
internal fun CategoryEntity.toCatalogCategory() = CatalogCategory(
    id = id,
    name = name,
    description = description,
    isActive = isActive,
    updatedAt = updatedAt
)
