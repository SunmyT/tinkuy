package com.proyecto.myapplicationtinkuy.data.repository

import com.proyecto.myapplicationtinkuy.data.local.dao.CategoryDao
import com.proyecto.myapplicationtinkuy.data.local.dao.ProductDao
import com.proyecto.myapplicationtinkuy.data.local.entity.ProductEntity
import com.proyecto.myapplicationtinkuy.data.mapper.UNASSIGNED_OWNER
import com.proyecto.myapplicationtinkuy.data.mapper.toCatalogCategory
import com.proyecto.myapplicationtinkuy.model.catalog.CatalogCategory
import com.proyecto.myapplicationtinkuy.model.catalog.ProductDraft
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class ProductRepositoryImpl(
    private val dao: ProductDao,
    private val categoryDao: CategoryDao,
    private val schedule: (String) -> Unit = {}
) : ProductRepository {

    // Observa los registros de la tabla local correspondiente.
    override fun observeAll(): Flow<List<ProductEntity>> = dao.observeAll()

    // Observa los productos activos en Room.
    override fun observeActive(): Flow<List<ProductEntity>> = dao.observeActive().map { products ->
        products.filter { it.ownerId.isNotBlank() && it.ownerId != UNASSIGNED_OWNER }
    }

    // Observa las categorías que usa el catálogo para clasificar los productos.
    override fun observeCategories(): Flow<List<CatalogCategory>> =
        categoryDao.observeAll().map { items -> items.map { it.toCatalogCategory() } }

    // Busca localmente el registro que corresponde a ese identificador.
    override suspend fun getById(id: String): ProductEntity? = dao.getById(id)

    // Guarda un nuevo producto activo en Room y programa su publicación.
    override suspend fun create(draft: ProductDraft): String {
        requireValid(draft)
        val id = UUID.randomUUID().toString()
        dao.upsert(draft.toEntity(id = id, isActive = true).copy(
            syncStatus = "PENDING_CREATE", writeRevision = UUID.randomUUID().toString()
        ))
        schedule(draft.ownerId)
        return id
    }

    // Edita un producto del propietario autorizado y deja el cambio listo para sincronizar.
    override suspend fun update(id: String, draft: ProductDraft) {
        requireValid(draft)
        val current = requireNotNull(dao.getById(id)) { "El producto no existe." }
        require(current.syncStatus != "RETIRED" && current.ownerId == draft.ownerId) { "Solo el propietario puede editar el producto." }
        require(dao.editOwned(id, draft.ownerId, draft.name.trim(), draft.description.trim(), draft.categoryId,
            draft.priceCents, draft.stock, draft.unit.trim(), draft.imagePath,
            UUID.randomUUID().toString()) == 1)
        schedule(draft.ownerId)
    }

    // Cambia la visibilidad del producto sin modificar su stock.
    override suspend fun setActive(id: String, ownerId: String, active: Boolean) {
        val current = requireNotNull(dao.getById(id)) { "El producto no existe." }
        require(ownerId.isNotBlank() && ownerId != UNASSIGNED_OWNER && current.ownerId == ownerId) {
            "Solo el propietario puede cambiar la visibilidad del producto."
        }
        require(current.syncStatus != "RETIRED") { "Este registro fue retirado del catálogo." }
        if (current.isActive == active) return
        require(dao.setActiveOwned(id, ownerId, active, UUID.randomUUID().toString()) == 1)
        schedule(ownerId)
    }

    // Comprueba los campos del producto antes de guardarlo.
    private fun requireValid(draft: ProductDraft) {
        require(draft.ownerId != UNASSIGNED_OWNER)
        draft.validationError()?.let { throw IllegalArgumentException(it) }
    }

    // Convierte los datos del formulario en un producto listo para guardar en Room.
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
        isActive = isActive
    )

}
