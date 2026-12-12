package com.proyecto.myapplicationtinkuy.model.catalog

// Muestra los favoritos de la cuenta que siguen activos y presentes en el catálogo.
// Si un producto deja de estar activo, su selección permanece guardada.
fun List<CatalogProduct>.visibleFavorites(favoriteIds: Set<String>): List<CatalogProduct> =
    filter { it.isActive && it.id in favoriteIds }
