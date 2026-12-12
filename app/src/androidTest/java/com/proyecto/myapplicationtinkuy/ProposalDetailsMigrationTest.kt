package com.proyecto.myapplicationtinkuy

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.local.migration.createProposalsTable
import com.proyecto.myapplicationtinkuy.data.local.entity.OrderEntity
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProposalDetailsMigrationTest {
    @Test
    // Comprueba que la base instalada se abra en la versión 16 de Room.
    fun installedDatabaseOpensAtVersion16() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = AppDatabase.get(context)
        assertEquals(16, database.openHelper.writableDatabase.version)
        val expectedPrefix = InstrumentationRegistry.getArguments().getString("legacyOrderPrefix")
        if (expectedPrefix != null) {
            database.openHelper.readableDatabase.query(
                """SELECT i.original_unit_price_cents FROM order_items i
                   JOIN orders o ON o.id = i.order_id WHERE upper(o.id) LIKE upper(?)""".trimIndent(),
                arrayOf("$expectedPrefix%")
            ).use { cursor ->
                check(cursor.moveToFirst()) { "No se encontró el pedido histórico esperado" }
                do {
                    check(cursor.isNull(0)) { "El pedido previo contiene un precio original inesperado" }
                } while (cursor.moveToNext())
            }
        }
    }

    @Test
    // Comprueba que actualizar desde Room 14 preserve las propuestas existentes y admita las nuevas.
    fun upgradesRoom14AndPreservesOldAndNewProposals() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "proposal-migration-${UUID.randomUUID()}.db"
        try {
            val fixture = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
            try {
                val db = fixture.openHelper.writableDatabase
                db.execSQL("DROP TABLE proposals")
                createProposalsTable(db)
                restorePreviousTable(db, "order_items")
                db.execSQL("INSERT INTO proposals VALUES ('legacy','quote','buyer','seller',4500,13500,2,'2099-01-01','PENDING',1,1,'SYNCED',NULL)")
                db.version = 14
            } finally {
                fixture.close()
            }
            val migrated = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .addMigrations(AppDatabase.MIGRATION_14_15, AppDatabase.MIGRATION_15_16).build()
            try {
                val dao = migrated.proposalDao()
                val legacy = checkNotNull(dao.find("legacy", "seller"))
                assertEquals(16, migrated.openHelper.writableDatabase.version)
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

    @Test
    // Comprueba que la migración desde Room 15 conserve los precios de propuestas y pedidos.
    fun upgradesRoom15WithoutChangingExistingProposalOrOrderPrices() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "historical-prices-${UUID.randomUUID()}.db"
        try {
            val fixture = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
            try {
                fixture.orderDao().insertOrder(OrderEntity("test-order", "buyer", "seller", "PROPOSAL",
                    "legacy", 20_000, "PENDING", 0, "SYNCED"))
                val db = fixture.openHelper.writableDatabase
                restorePreviousTable(db, "proposals")
                restorePreviousTable(db, "order_items")
                db.execSQL("INSERT INTO proposals VALUES ('legacy','quote','buyer','seller',4500,9000,2,'2099-01-01','ACCEPTED',1,1,'SYNCED',NULL,'Medidas especiales')")
                db.execSQL("INSERT INTO order_items VALUES ('test-order',0,'product',2,'Textil',4500)")
                db.version = 15
            } finally {
                fixture.close()
            }
            val migrated = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .addMigrations(AppDatabase.MIGRATION_15_16).build()
            try {
                val proposal = checkNotNull(migrated.proposalDao().find("legacy", "buyer"))
                val order = checkNotNull(migrated.orderDao().findById("test-order"))
                assertEquals(16, migrated.openHelper.writableDatabase.version)
                assertEquals(4500L, proposal.unitPriceCents)
                assertEquals(9000L, proposal.totalCents)
                assertEquals("Medidas especiales", proposal.details)
                assertEquals(4500L, order.items.single().unitPriceCents)
                assertEquals(2, order.items.single().quantity)
                assertNull(proposal.originalUnitPriceCents)
                assertNull(order.items.single().originalUnitPriceCents)
            } finally {
                migrated.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    // Recrea la versión anterior de una tabla para comprobar su migración.
    private fun restorePreviousTable(db: SupportSQLiteDatabase, table: String) {
        val definitions = db.query("SELECT sql FROM sqlite_master WHERE tbl_name = ? AND sql IS NOT NULL ORDER BY type DESC",
            arrayOf(table)).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }
        db.execSQL("DROP TABLE `$table`")
        definitions.forEach { sql ->
            db.execSQL(sql.replace(", `original_unit_price_cents` INTEGER", ""))
        }
    }
}
