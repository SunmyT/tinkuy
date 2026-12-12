package com.proyecto.myapplicationtinkuy.data.mapper

import com.proyecto.myapplicationtinkuy.data.local.entity.BuyerProfileEntity
import com.proyecto.myapplicationtinkuy.model.buyer.BuyerProfile

// Convierte un registro local en los datos que usa el formulario de perfil.
internal fun BuyerProfileEntity.toProfile() = BuyerProfile(
    name, phone, department, province, district, names, surnames, email, photoPath
)

// Convierte el perfil de la pantalla en un registro asociado a su cuenta.
internal fun BuyerProfile.toEntity(uid: String) = BuyerProfileEntity(
    uid, name, phone, department, province, district, names, surnames, email, photoPath
)
