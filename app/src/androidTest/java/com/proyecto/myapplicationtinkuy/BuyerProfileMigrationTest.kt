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
    fun upgradesVersionTenWithoutChangingProfileOrFavorites() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "buyer-profile-v10-${UUID.randomUUID()}.db"
        try {
            val fixture = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
            try {
                val sqlite = fixture.openHelper.writableDatabase
                // Build the v10 fixture using the original profile table definition.
                sqlite.execSQL("DROP TABLE buyer_profiles")
                createBuyerTables(sqlite)
                sqlite.execSQL("INSERT INTO buyer_profiles VALUES ('buyer-a','Rosa Quispe','1234567','Cusco','Calca','Pisac')")
                sqlite.execSQL("INSERT INTO favorites VALUES ('buyer-a','product-a')")
                sqlite.execSQL("DROP TABLE proposals")
                sqlite.execSQL("DROP TABLE quotes")
                sqlite.execSQL("DROP TABLE cart_items")
                com.proyecto.myapplicationtinkuy.data.local.entity.createQuotesTable(sqlite)
                com.proyecto.myapplicationtinkuy.data.local.migration.migrateCartToV3(sqlite)
                sqlite.version = 10
            } finally {
                fixture.close()
            }

            val migrated = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .addMigrations(AppDatabase.MIGRATION_10_11, AppDatabase.MIGRATION_11_12)
                .build()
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
