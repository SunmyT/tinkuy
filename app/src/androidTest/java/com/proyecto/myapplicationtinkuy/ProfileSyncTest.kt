package com.proyecto.myapplicationtinkuy

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.mapper.toEntity
import com.proyecto.myapplicationtinkuy.data.repository.RoomBuyerRepository
import com.proyecto.myapplicationtinkuy.model.buyer.BuyerProfile
import com.proyecto.myapplicationtinkuy.sync.SyncStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProfileSyncTest {
    @Test
    // Comprueba que el perfil remoto se recupere y conserve una ubicación que solo estaba en la copia local.
    fun existingRemoteProfileRecoversOverLegacyCacheAndKeepsLocalLocation() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            db.buyerDao().insertProfile(BuyerProfile("Nombre anterior", district = "Pisac").toEntity("a"))
            val repository = RoomBuyerRepository(db.buyerDao())
            val photo = "https://res.cloudinary.com/demo/image/upload/profile.webp"
            repository.acceptRemote(BuyerProfile("Rosa Quispe", photoPath = photo).toEntity("a").copy(updatedAt = 10))
            val recovered = checkNotNull(repository.syncCandidate("a"))
            assertEquals("Rosa Quispe", recovered.name)
            assertEquals("Pisac", recovered.district)
            assertEquals(photo, recovered.photoPath)
            assertEquals(SyncStatus.SYNCED.name, recovered.syncStatus)
            assertNull(recovered.revision)
        } finally {
            db.close()
        }
    }

    @Test
    // Comprueba que la confirmación de una edición antigua no limpie una edición nueva ni afecte otra cuenta.
    fun oldAcknowledgmentCannotClearANewerEditOrAnotherAccount() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val repository = RoomBuyerRepository(db.buyerDao())
            repository.createProfile("a", BuyerProfile("Rosa Quispe", district = "Pisac"))
            val first = checkNotNull(repository.syncCandidate("a"))
            repository.saveProfile("a", BuyerProfile("Rosa Vega", district = "Pisac"))
            val latest = checkNotNull(repository.syncCandidate("a"))
            assertNotEquals(first.revision, latest.revision)

            val remoteA = BuyerProfile("Rosa Quispe").toEntity("a").copy(updatedAt = 10)
            repository.acceptRemote(remoteA)
            repository.acknowledge("a", checkNotNull(first.revision))
            assertEquals(latest, repository.syncCandidate("a"))
            assertNull(repository.syncCandidate("b"))

            repository.acknowledge("a", checkNotNull(latest.revision))
            assertEquals(latest.name, repository.syncCandidate("a")?.name)
            repository.acceptRemote(remoteA.copy(name = latest.name, createdAt = 10))
            assertEquals(SyncStatus.SYNCED.name, repository.syncCandidate("a")?.syncStatus)
            assertEquals("Pisac", repository.syncCandidate("a")?.district)
            assertNull(repository.syncCandidate("a")?.revision)
            repository.saveProfile("a", BuyerProfile(latest.name, district = "Calca"))
            val locationUpdate = checkNotNull(repository.syncCandidate("a"))
            assertEquals(SyncStatus.PENDING_UPDATE.name, locationUpdate.syncStatus)
            repository.acknowledge("a", checkNotNull(locationUpdate.revision))
            repository.acceptRemote(remoteA.copy(phone = "987654321", updatedAt = 11))
            assertEquals("987654321", repository.syncCandidate("a")?.phone)
            assertEquals("Calca", repository.syncCandidate("a")?.district)
        } finally {
            db.close()
        }
    }
}
