package com.proyecto.myapplicationtinkuy.model.catalog

/** Datos que el productor llena para crear o editar un producto. El precio va en céntimos. */
data class ProductDraft(
    val ownerId: String,
    val categoryId: String?,
    val name: String,
    val description: String,
    val priceCents: Long,
    val stock: Int,
    val unit: String,
    val imagePath: String = "",
    val producer: String = "",
    val region: String = ""
) {
    /** Mensaje de error para mostrar en el formulario, o null si los datos son válidos. */
    fun validationError(): String? = when {
        ownerId.isBlank() -> "Falta el productor dueño del producto."
        name.isBlank() -> "El nombre es obligatorio."
        priceCents <= 0L -> "El precio debe ser mayor que cero."
        stock < 0 -> "El stock no puede ser negativo."
        unit.isBlank() -> "La unidad es obligatoria."
        else -> null
    }
}
