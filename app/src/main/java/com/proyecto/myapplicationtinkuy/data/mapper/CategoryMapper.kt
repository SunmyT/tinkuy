package com.proyecto.myapplicationtinkuy.data.mapper

import com.proyecto.myapplicationtinkuy.Category

// Obtiene el identificador que usa el catálogo para esta categoría.
internal fun Category.categoryId(): String = name.lowercase()
