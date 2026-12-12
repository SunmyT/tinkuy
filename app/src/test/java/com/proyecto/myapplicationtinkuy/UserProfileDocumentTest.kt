package com.proyecto.myapplicationtinkuy

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.proyecto.myapplicationtinkuy.data.remote.UserProfileDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserProfileDocumentTest {
    private val photo = "https://res.cloudinary.com/demo/image/upload/profile.webp"
    private val legacy = mapOf(
        "uid" to "buyer-a", "names" to "Rosa", "surnames" to "Quispe",
        "email" to "rosa@example.test", "phone" to "987654321",
        "photoPath" to photo, "updatedAt" to 1_800_000_000_000L
    )

    @Test
    // Comprueba que el perfil antiguo conserve la fecha de auditoría y la foto del servidor al guardarse.
    fun legacyProfileKeepsNumericAuditAndServerPhotoWhenSaved() {
        val profile = UserProfileDocument.decode("buyer-a", legacy)
        assertNull(profile.createdAt)
        assertEquals(1_800_000_000_000_000L, profile.updatedAt)
        assertEquals(photo, profile.photoPath)
        val update = UserProfileDocument.writeFields(
            profile.copy(photoPath = null), "rosa@example.test", legacy, 1_800_000_001_000L
        )
        assertEquals(1_800_000_001_000L, update["updatedAt"])
        assertFalse(update.containsKey("createdAt"))
        assertFalse(update.containsKey("photoPath"))
        assertEquals(photo, UserProfileDocument.decode("buyer-a", legacy + update).photoPath)
    }

    @Test
    // Comprueba que la ubicación se recupere y que una edición vacía no la borre.
    fun savedLocationsSurviveReloadAndEmptyEditsDoNotOverwriteThem() {
        val profile = UserProfileDocument.decode("buyer-a", legacy)
            .copy(department = "Cusco", province = "Calca", district = "Pisac")
        val saved = legacy + UserProfileDocument.writeFields(profile, "rosa@example.test", legacy, 1_800_000_001_000L)
        val reloaded = UserProfileDocument.decode("buyer-a", saved)
        assertEquals(UserProfileDocument.locationFields(profile), UserProfileDocument.locationFields(reloaded))
        val emptyEdit = UserProfileDocument.writeFields(
            profile.copy(department = "", province = "", district = ""), "rosa@example.test", saved, 1_800_000_002_000L
        )
        assertTrue(emptyEdit.keys.intersect(setOf("department", "province", "district")).isEmpty())
        assertEquals("Pisac", UserProfileDocument.decode("buyer-a", saved + emptyEdit).district)
    }

    @Test
    // Comprueba que se puedan comparar las fechas de auditoría con distintos formatos.
    fun auditValuesAreComparableAcrossRepresentations() {
        for (value in listOf(1_800_000_000L, 1_800_000_000_000.0, 1_800_000_000_000_000L, Timestamp(1_800_000_000, 0))) {
            assertEquals(1_800_000_000_000_000L, UserProfileDocument.decode("buyer-a", legacy + ("updatedAt" to value)).updatedAt)
        }
    }

    @Test
    // Comprueba que se usen las fechas del servidor al crear un perfil nuevo.
    fun aMissingProfileUsesServerTimestampsOnCreation() {
        val profile = UserProfileDocument.decode("buyer-a", legacy)
        val created = UserProfileDocument.writeFields(profile, "rosa@example.test", null, 1_800_000_001_000L)
        assertTrue(created["createdAt"] is FieldValue)
        assertTrue(created["updatedAt"] is FieldValue)
        assertEquals(photo, created["photoPath"])
    }

    @Test(expected = IllegalStateException::class)
    // Comprueba que se rechacen los datos de perfil que corresponden a otro UID.
    fun foreignUidIsRejected() {
        UserProfileDocument.decode("buyer-b", legacy)
    }
}
