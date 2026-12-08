package com.proyecto.myapplicationtinkuy

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.local.migration.createProposalsTable
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProposalDetailsMigrationTest {
    @Test
    fun installedDatabaseOpensAtVersion15() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = AppDatabase.get(context)
        assertEquals(15, database.openHelper.writableDatabase.version)
    }

    @Test
    fun upgradesRoom14AndPreservesOldAndNewProposals() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "proposal-migration-${UUID.randomUUID()}.db"
        try {
            val fixture = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
            try {
                val db = fixture.openHelper.writableDatabase
                db.execSQL("DROP TABLE proposals")
                createProposalsTable(db)
                db.execSQL("INSERT INTO proposals VALUES ('legacy','quote','buyer','seller',4500,13500,2,'2099-01-01','PENDING',1,1,'SYNCED',NULL)")
                db.version = 14
            } finally {
                fixture.close()
            }
            val migrated = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .addMigrations(AppDatabase.MIGRATION_14_15).build()
            try {
                val dao = migrated.proposalDao()
                val legacy = checkNotNull(dao.find("legacy", "seller"))
                assertEquals(15, migrated.openHelper.writableDatabase.version)
                assertEquals(13500L, legacy.totalCents)
                assertNull(legacy.details)
                dao.insert(legacy.copy(id = "new", details = "Tejido a medida"))
                assertEquals("Tejido a medida", dao.find("new", "buyer")?.details)
                assertEquals(legacy, dao.find("legacy", "buyer"))
            } finally {
                migrated.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
