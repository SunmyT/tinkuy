package com.proyecto.myapplicationtinkuy.data.mapper

import com.proyecto.myapplicationtinkuy.data.local.entity.CategoryEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.ProductEntity
import com.proyecto.myapplicationtinkuy.model.catalog.CatalogCategory
import com.proyecto.myapplicationtinkuy.model.catalog.CatalogProduct

internal fun ProductEntity.toCatalogProduct() = CatalogProduct(
    id = id,
    ownerId = ownerId,
    categoryId = categoryId,
    name = title,
    description = description,
    priceCents = unitPrice * 100L,
    stock = stock,
    unit = unit,
    imagePath = photoName,
    isActive = isActive,
    producer = producer,
    region = region
)

internal fun CategoryEntity.toCatalogCategory() = CatalogCategory(
    id = id,
    name = name,
    description = description,
    isActive = isActive,
    updatedAt = updatedAt
)
