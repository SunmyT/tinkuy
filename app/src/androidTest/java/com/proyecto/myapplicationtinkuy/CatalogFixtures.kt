package com.proyecto.myapplicationtinkuy

import com.proyecto.myapplicationtinkuy.data.local.entity.CategoryEntity
import com.proyecto.myapplicationtinkuy.data.local.entity.ProductEntity
import com.proyecto.myapplicationtinkuy.data.mapper.categoryId
import com.proyecto.myapplicationtinkuy.model.order.ShopOrderItem

internal enum class Product(val title: String, val unitPrice: Int, val category: Category?) {
    Alpaca("Tejido de Alpaca", 85, Category.Textiles),
    Ceramic("Cerámica de Chulucanas", 80, Category.Ceramics),
    Sheep("Tejido de Oveja", 69, Category.Textiles),
    Retablo("Retablo ayacuchano", 120, null),
    Coffee("Café peruano en grano", 28, Category.Food);

    // Convierte el producto de prueba en un registro que Room puede guardar.
    fun toEntity() = ProductEntity(
        id = name, ownerId = "unassigned", categoryId = category?.categoryId(),
        name = title, description = "Ficha de prueba", priceCents = unitPrice * 100L,
        stock = 20, unit = "unidad", imagePath = "", isActive = true,
        producer = "Productor de prueba", region = if (this == Ceramic) "Piura" else "Cusco"
    )

    // Prepara una línea de pedido con la cantidad y el precio de prueba.
    fun line(quantity: Int, unitPrice: Int = this.unitPrice) =
        ShopOrderItem(quantity, title, unitPrice * 100L, name)
}

// Prepara las categorías que se usan en los escenarios de prueba.
internal fun fixtureCategories() = Category.entries.filter { it != Category.All }.map {
    CategoryEntity(it.categoryId(), it.label, "", true, 0L)
}

// Prepara el catálogo de prueba con productos que pertenecen al productor indicado.
internal fun fixtureProducts(ownerId: String = "producer-test") =
    Product.entries.map { it.toEntity().copy(ownerId = ownerId) }
