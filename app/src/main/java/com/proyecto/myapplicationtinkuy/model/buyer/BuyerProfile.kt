package com.proyecto.myapplicationtinkuy.model.buyer

import java.io.Serializable

internal data class BuyerProfile(
    val name: String,
    val phone: String = "",
    val department: String = "",
    val province: String = "",
    val district: String = "",
    val names: String? = null,
    val surnames: String? = null,
    val email: String? = null,
    val photoPath: String? = null
) : Serializable {
    // Normaliza los datos del perfil antes de validarlos o guardarlos.
    fun normalized(): BuyerProfile = copy(
        name = name.trim(),
        phone = phone.trim(),
        department = department.trim(),
        province = province.trim(),
        district = district.trim()
    )

    // Indica qué dato del perfil se debe corregir antes de guardarlo.
    fun validationMessage(): String? = when {
        name.length !in 2..120 -> "Escribe un nombre de entre 2 y 120 caracteres."
        phone.isNotEmpty() &&
            (phone.length > 32 || !phone.matches(Regex("""\+?[0-9 ()-]+""")) ||
                phone.count(Char::isDigit) !in 7..15) ->
            "Escribe un teléfono válido con 7 a 15 dígitos."
        listOf(department, province, district).any { it.length > 80 } ->
            "Usa hasta 80 caracteres por campo de ubicación."
        else -> null
    }
}
