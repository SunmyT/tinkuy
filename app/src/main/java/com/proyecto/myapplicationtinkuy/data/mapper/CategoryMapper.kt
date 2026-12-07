package com.proyecto.myapplicationtinkuy.data.mapper

import com.proyecto.myapplicationtinkuy.Category
import com.proyecto.myapplicationtinkuy.data.local.entity.CategoryEntity

/** Id de categoría para Room y Firestore: el nombre de la enum en minúsculas (textiles, ceramics, food). */
internal fun Category.categoryId(): String = name.lowercase()

/** Categorías iniciales: las mismas de la enum, sin "Todos" (que es solo un filtro de pantalla). */
internal fun seedCategories(): List<CategoryEntity> =
    Category.entries.filter { it != Category.All }.map {
        CategoryEntity(
            id = it.categoryId(),
            name = it.label,
            description = "Productos de ${it.label.lowercase()}",
            isActive = true,
            updatedAt = 0L
        )
    }
