package com.proyecto.myapplicationtinkuy

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.local.createBuyerTables
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BuyerProfileMigrationTest {
    @Test
    // Comprueba que actualizar Room desde la versión 10 conserve el perfil y los favoritos.
    fun upgradesVersionTenWithoutChangingProfileOrFavorites() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "buyer-profile-v10-${UUID.randomUUID()}.db"
        try {
            val fixture = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
            try {
                val sqlite = fixture.openHelper.writableDatabase
                // Prepara un perfil con la estructura que tenía Room en la versión 10.
                sqlite.execSQL("DROP TABLE buyer_profiles")
                createBuyerTables(sqlite)
                sqlite.execSQL("INSERT INTO buyer_profiles VALUES ('buyer-a','Rosa Quispe','1234567','Cusco','Calca','Pisac')")
                sqlite.execSQL("INSERT INTO favorites VALUES ('buyer-a','product-a')")
                AppDatabase.MIGRATION_10_11.migrate(sqlite)
            } finally {
                fixture.close()
            }

            val migrated = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
            try {
                val dao = migrated.buyerDao()
                val profile = checkNotNull(dao.findProfile("buyer-a"))
                assertEquals("Rosa Quispe", profile.name)
                assertEquals("Pisac", profile.district)
                assertNull(profile.surnames)
                assertNull(profile.syncStatus)
                assertNull(dao.findProfile("buyer-b"))
                migrated.openHelper.writableDatabase.query("SELECT product_id FROM favorites").use {
                    check(it.moveToFirst())
                    assertEquals("product-a", it.getString(0))
                }
            } finally {
                migrated.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }
}
