package com.proyecto.myapplicationtinkuy.data.mapper

import com.proyecto.myapplicationtinkuy.data.local.entity.BuyerProfileEntity
import com.proyecto.myapplicationtinkuy.model.buyer.BuyerProfile

internal fun BuyerProfileEntity.toProfile() = BuyerProfile(
    name, phone, department, province, district, names, surnames, email, photoPath
)

internal fun BuyerProfile.toEntity(uid: String) = BuyerProfileEntity(
    uid, name, phone, department, province, district, names, surnames, email, photoPath
)
