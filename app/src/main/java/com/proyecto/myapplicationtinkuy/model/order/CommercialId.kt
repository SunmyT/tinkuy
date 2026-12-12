package com.proyecto.myapplicationtinkuy.model.order

import java.util.UUID

// Genera un UUID que distingue las operaciones comerciales nuevas de las antiguas.
internal fun newCommercialId(): String {
    val random = UUID.randomUUID()
    return UUID((random.mostSignificantBits and 0xF000L.inv()) or 0x8000L, random.leastSignificantBits).toString()
}
