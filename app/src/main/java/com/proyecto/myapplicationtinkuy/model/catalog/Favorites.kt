package com.proyecto.myapplicationtinkuy.model.catalog

/**
 * Favoritos que la cuenta puede ver: los ids guardados en Room que además siguen activos en el catálogo.
 * Un producto desactivado conserva su favorito guardado, pero deja de mostrarse y de contarse.
 */
fun List<CatalogProduct>.visibleFavorites(favoriteIds: Set<String>): List<CatalogProduct> =
    filter { it.isActive && it.id in favoriteIds }
