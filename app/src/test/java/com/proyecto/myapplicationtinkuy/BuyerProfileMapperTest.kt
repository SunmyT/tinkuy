package com.proyecto.myapplicationtinkuy

import com.proyecto.myapplicationtinkuy.data.mapper.toEntity
import com.proyecto.myapplicationtinkuy.data.mapper.toProfile
import com.proyecto.myapplicationtinkuy.model.buyer.BuyerProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BuyerProfileMapperTest {
    @Test
    // Comprueba que se conserven el nombre anterior y la ubicación sin deducir un apellido.
    fun preservesLegacyNameAndLocationWithoutGuessingSurnames() {
        val profile = BuyerProfile("Rosa Quispe", district = "Pisac")
        val row = profile.toEntity("firebase-uid")
        assertEquals("firebase-uid", row.ownerId)
        assertNull(row.surnames)
        assertEquals(profile, row.toProfile())
    }

    @Test
    // Comprueba que los datos usados al registrar la cuenta se conserven al convertir el perfil.
    fun preservesRegistrationFields() {
        val profile = BuyerProfile(
            name = "Rosa Quispe",
            names = "Rosa",
            surnames = "Quispe",
            email = "rosa@example.test",
            phone = "987654321"
        )
        assertEquals(profile, profile.toEntity("firebase-uid").toProfile())
    }
}
