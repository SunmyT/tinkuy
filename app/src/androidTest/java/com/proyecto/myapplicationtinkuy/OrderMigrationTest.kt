package com.proyecto.myapplicationtinkuy

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.local.migration.migrateOrderEventsToV8
import com.proyecto.myapplicationtinkuy.data.local.migration.migrateOrderMoneyToV6
import com.proyecto.myapplicationtinkuy.data.local.migration.migrateOrderOriginToV7
import com.proyecto.myapplicationtinkuy.data.local.migration.migrateOrderStatusesToV5
import com.proyecto.myapplicationtinkuy.data.local.migration.migrateOrdersToV4
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OrderMigrationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    // Comprueba que los pedidos mantengan sus líneas y su orden de presentación al migrar a UUID.
    fun existingOrdersKeepTheirItemsDataAndDisplayOrderWithUuidIds() {
        val name = "order-v3-" + UUID.randomUUID() + ".db"
        try {
            openLegacyDatabase(name).use { db ->
                migrateOrdersToV4(db)

                db.query("SELECT id, owner_id, request_id, created_epoch_day, status, shipping FROM orders ORDER BY rowid").use { c ->
                    assertEquals(3, c.count)
                    val requests = mutableListOf<String>()
                    val ids = mutableSetOf<String>()
                    while (c.moveToNext()) {
                        UUID.fromString(c.getString(0)) // todos son UUID válidos
                        ids += c.getString(0)
                        requests += c.getString(2)
                    }
                    assertEquals(3, ids.size)
                    assertEquals(listOf("sample-proposal:Sheep", "cart-2", "cart-1"), requests)
                }
                db.query("SELECT owner_id, created_epoch_day, status, shipping FROM orders WHERE request_id = 'cart-1'").use { c ->
                    c.moveToFirst()
                    assertEquals("buyer-a", c.getString(0))
                    assertEquals(20_422L, c.getLong(1))
                    assertEquals("Pending", c.getString(2))
                    assertEquals(10, c.getInt(3))
                }

                db.query(
                    "SELECT o.request_id, i.position, i.product_id, i.quantity, i.unit_price " +
                        "FROM order_items i JOIN orders o ON o.id = i.order_id ORDER BY o.request_id"
                ).use { c ->
                    assertEquals(3, c.count)
                    c.moveToFirst()
                    assertEquals("cart-1", c.getString(0))
                    assertEquals("Alpaca", c.getString(2))
                    assertEquals(2, c.getInt(3))
                    assertEquals(85, c.getInt(4))
                }
                db.query("SELECT name FROM sqlite_master WHERE name IN ('order_id_map','orders_stage','order_items_stage')").use {
                    assertEquals(0, it.count) // sin tablas temporales
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    // Comprueba que los estados antiguos se traduzcan a los estados que usa el código actual.
    fun oldStatusNamesBecomeTheTeamContractNames() {
        val name = "order-v3-" + UUID.randomUUID() + ".db"
        try {
            openLegacyDatabase(name).use { db ->
                migrateOrdersToV4(db)
                migrateOrderStatusesToV5(db)
                db.query("SELECT request_id, status FROM orders ORDER BY request_id").use { c ->
                    val result = buildMap { while (c.moveToNext()) put(c.getString(0), c.getString(1)) }
                    assertEquals(
                        mapOf("cart-1" to "PENDING", "cart-2" to "DELIVERED", "sample-proposal:Sheep" to "IN_PRODUCTION"),
                        result
                    )
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    // Comprueba que la migración guarde el nombre del producto y convierta los importes a céntimos.
    fun linesGetAHistoricalNameAndPricesAndShippingBecomeCents() {
        val name = "order-v3-" + UUID.randomUUID() + ".db"
        try {
            openLegacyDatabase(name).use { db ->
                migrateOrdersToV4(db)
                migrateOrderStatusesToV5(db)
                migrateOrderMoneyToV6(db)

                db.query("SELECT shipping_cents FROM orders WHERE request_id = 'cart-1'").use { c ->
                    c.moveToFirst()
                    assertEquals(1_000L, c.getLong(0)) // 10 soles
                }
                db.query(
                    "SELECT i.product_name, i.quantity, i.unit_price_cents FROM order_items i " +
                        "JOIN orders o ON o.id = i.order_id WHERE o.request_id = 'cart-1'"
                ).use { c ->
                    c.moveToFirst()
                    assertEquals("Tejido de Alpaca", c.getString(0)) // nombre tomado del catálogo
                    assertEquals(2, c.getInt(1))
                    assertEquals(8_500L, c.getLong(2)) // 85 soles
                }
                // Producto que ya no está en el catálogo: se usa su id como nombre.
                db.query("SELECT product_name FROM order_items WHERE product_id = 'Ceramic'").use { c ->
                    c.moveToFirst()
                    assertEquals("Ceramic", c.getString(0))
                }
                // El orden de la lista se conserva.
                db.query("SELECT request_id FROM orders ORDER BY rowid").use { c ->
                    val requests = buildList { while (c.moveToNext()) add(c.getString(0)) }
                    assertEquals(listOf("sample-proposal:Sheep", "cart-2", "cart-1"), requests)
                }
                db.query("SELECT name FROM sqlite_master WHERE name IN ('orders_stage','order_items_stage')").use {
                    assertEquals(0, it.count)
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    // Comprueba cómo se conservan el comprador, el productor y el origen al migrar pedidos antiguos.
    fun ordersGetBuyerProducerAndSourceFromTheOldColumns() {
        val name = "order-v3-" + UUID.randomUUID() + ".db"
        try {
            openLegacyDatabase(name).use { db ->
                migrateOrdersToV4(db)
                migrateOrderStatusesToV5(db)
                migrateOrderMoneyToV6(db)
                migrateOrderOriginToV7(db)

                db.query("SELECT source_id, buyer_id, producer_id, source_type FROM orders ORDER BY rowid").use { c ->
                    val rows = buildList { while (c.moveToNext()) add(listOf(c.getString(0), c.getString(1), c.getString(2), c.getString(3))) }
                    assertEquals(
                        listOf(
                            listOf("sample-proposal:Sheep", "buyer-a", "unassigned", "PROPOSAL"),
                            listOf("cart-2", "buyer-a", "unassigned", "CART"),
                            listOf("cart-1", "buyer-a", "unassigned", "CART")
                        ),
                        rows
                    )
                }
                // Las líneas siguen ligadas a su pedido.
                db.query("SELECT COUNT(*) FROM order_items i JOIN orders o ON o.id = i.order_id").use { c ->
                    c.moveToFirst()
                    assertEquals(3, c.getInt(0))
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    // Comprueba que los pedidos migrados reciban un primer evento y queden pendientes de sincronización.
    fun existingOrdersGetAnInitialEventAndPendingCreateSync() {
        val name = "order-v3-" + UUID.randomUUID() + ".db"
        try {
            openLegacyDatabase(name).use { db ->
                migrateOrdersToV4(db)
                migrateOrderStatusesToV5(db)
                migrateOrderMoneyToV6(db)
                migrateOrderOriginToV7(db)
                migrateOrderEventsToV8(db)

                db.query("SELECT DISTINCT sync_status FROM orders").use { c ->
                    assertEquals(1, c.count)
                    c.moveToFirst()
                    assertEquals("PENDING_CREATE", c.getString(0))
                }
                db.query(
                    "SELECT e.id, e.from_status, e.to_status, e.actor_id, e.created_at FROM order_events e " +
                        "JOIN orders o ON o.id = e.order_id WHERE o.source_id = 'cart-2'"
                ).use { c ->
                    assertEquals(1, c.count)
                    c.moveToFirst()
                    UUID.fromString(c.getString(0))
                    assertEquals(true, c.isNull(1))
                    assertEquals("DELIVERED", c.getString(2))
                    assertEquals("buyer-a", c.getString(3))
                    assertEquals(20_421L * 86_400_000L, c.getLong(4))
                }
                db.query("SELECT COUNT(*) FROM order_events").use { c ->
                    c.moveToFirst()
                    assertEquals(3, c.getInt(0)) // un evento por pedido
                }
                db.query("SELECT name FROM sqlite_master WHERE name IN ('orders_stage','order_items_stage')").use {
                    assertEquals(0, it.count)
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    // Compara las tablas migradas con las que Room crea en una instalación nueva.
    fun migratedTablesMatchTheOnesRoomCreatesFromTheEntities() {
        val legacyName = "order-v3-" + UUID.randomUUID() + ".db"
        val freshName = "order-fresh-" + UUID.randomUUID() + ".db"
        val fresh = Room.databaseBuilder(context, AppDatabase::class.java, freshName).build()
        try {
            val expected = fresh.openHelper.writableDatabase
            openLegacyDatabase(legacyName).use { migrated ->
                migrateOrdersToV4(migrated)
                migrateOrderStatusesToV5(migrated)
                migrateOrderMoneyToV6(migrated)
                migrateOrderOriginToV7(migrated)
                migrateOrderEventsToV8(migrated)
                com.proyecto.myapplicationtinkuy.data.local.migration.migrateOrderSyncToV13(migrated)
                com.proyecto.myapplicationtinkuy.data.local.migration.createProposalsTable(migrated)
                AppDatabase.MIGRATION_15_16.migrate(migrated)
                for (table in listOf("orders", "order_items", "order_events")) {
                    assertEquals("Columnas de $table", describeColumns(expected, table), describeColumns(migrated, table))
                    assertEquals("Índices de $table", describeIndices(expected, table), describeIndices(migrated, table))
                    assertEquals("Claves foráneas de $table", describeForeignKeys(expected, table), describeForeignKeys(migrated, table))
                }
            }
        } finally {
            fresh.close()
            context.deleteDatabase(freshName)
            context.deleteDatabase(legacyName)
        }
    }

    @Test
    // Comprueba que ambos esquemas de la versión 4 conserven carritos, cotizaciones y pedidos al actualizarse.
    fun upgradesBothVersionFourSchemasWithoutLosingCartQuotesOrOrders() {
        for (hasProposalsTable in listOf(false, true)) {
            val name = "integrated-v4-${UUID.randomUUID()}.db"
            try {
                openLegacyDatabase(name).use { legacy ->
                    AppDatabase.MIGRATION_2_3.migrate(legacy)
                    legacy.execSQL("INSERT INTO carts VALUES ('buyer-a', 'checkout-a')")
                    legacy.execSQL("INSERT INTO cart_items VALUES ('buyer-a', 'Alpaca', 2)")
                    legacy.execSQL("INSERT INTO quotes VALUES ('buyer-a', 'request-a', 'Alpaca', 'Alpaca', 'Productor', 2, 'Detalle', 1)")
                    if (hasProposalsTable) {
                        com.proyecto.myapplicationtinkuy.data.local.migration.createProposalsTable(legacy)
                        legacy.execSQL("INSERT INTO proposals VALUES ('proposal-a','request-a','buyer-a','producer-a',2550,5100,3,'2099-01-01','ACCEPTED',1,1,'PENDING_UPDATE',NULL)")
                        legacy.execSQL("UPDATE orders SET request_id = 'proposal:proposal-a' WHERE request_id = 'cart-1'")
                    } else {
                        AppDatabase.MIGRATION_3_4.migrate(legacy)
                    }
                    legacy.version = 4
                }
                val room = Room.databaseBuilder(context, AppDatabase::class.java, name)
                    .addMigrations(AppDatabase.MIGRATION_4_12, AppDatabase.MIGRATION_12_13,
                        AppDatabase.MIGRATION_13_14, AppDatabase.MIGRATION_14_15, AppDatabase.MIGRATION_15_16)
                    .build()
                try {
                        val db = room.openHelper.writableDatabase
                        db.query("SELECT id, quantity FROM cart_items").use {
                            check(it.moveToFirst())
                            UUID.fromString(it.getString(0))
                            assertEquals(2, it.getInt(1))
                        }
                        db.query("SELECT request_id FROM quotes").use {
                            check(it.moveToFirst())
                            assertEquals("request-a", it.getString(0))
                        }
                        db.query("SELECT id FROM orders").use {
                            assertEquals(3, it.count)
                            while (it.moveToNext()) UUID.fromString(it.getString(0))
                        }
                        db.query("SELECT id FROM proposals").use { assertEquals(if (hasProposalsTable) 1 else 0, it.count) }
                        if (hasProposalsTable) {
                            db.query("SELECT id FROM orders WHERE source_type = 'PROPOSAL' AND source_id = 'proposal-a'").use {
                                assertEquals(1, it.count)
                            }
                        }
                    } finally {
                    room.close()
                }
            } finally {
                context.deleteDatabase(name)
            }
        }
    }

    // Prepara una base con el esquema antiguo y los registros necesarios para probar la migración.
    private fun openLegacyDatabase(name: String): SupportSQLiteDatabase {
        val callback = object : SupportSQLiteOpenHelper.Callback(3) {
            // Inicializa el componente cuando Android lo crea.
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE products (
                        id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, producer TEXT NOT NULL,
                        region TEXT NOT NULL, unitPrice INTEGER NOT NULL, category TEXT,
                        description TEXT NOT NULL, photoName TEXT NOT NULL
                    )
                """.trimIndent())
                db.execSQL("INSERT INTO products VALUES ('Alpaca','Tejido de Alpaca','Tejidos Killa','Cusco',85,'Textiles','','Alpaca')")
                db.execSQL("""
                    CREATE TABLE orders (
                        id INTEGER NOT NULL PRIMARY KEY, owner_id TEXT NOT NULL, request_id TEXT NOT NULL,
                        created_epoch_day INTEGER NOT NULL, status TEXT NOT NULL, shipping INTEGER NOT NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE UNIQUE INDEX index_orders_owner_id_request_id ON orders (owner_id, request_id)")
                db.execSQL("""
                    CREATE TABLE order_items (
                        order_id INTEGER NOT NULL, position INTEGER NOT NULL, product_id TEXT NOT NULL,
                        quantity INTEGER NOT NULL, unit_price INTEGER NOT NULL,
                        PRIMARY KEY(order_id, position),
                        FOREIGN KEY(order_id) REFERENCES orders(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("INSERT INTO orders VALUES (156154, 'buyer-a', 'sample-proposal:Sheep', 20420, 'InProgress', 0)")
                db.execSQL("INSERT INTO orders VALUES (156156, 'buyer-a', 'cart-1', 20422, 'Pending', 10)")
                db.execSQL("INSERT INTO orders VALUES (156155, 'buyer-a', 'cart-2', 20421, 'Delivered', 0)")
                db.execSQL("INSERT INTO order_items VALUES (156156, 0, 'Alpaca', 2, 85)")
                db.execSQL("INSERT INTO order_items VALUES (156155, 0, 'Ceramic', 1, 80)")
                db.execSQL("INSERT INTO order_items VALUES (156154, 0, 'Sheep', 1, 69)")
            }

            // Únicamente actualiza la estructura que necesita el caso para representar la versión antigua.
            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val config = SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(callback).build()
        return FrameworkSQLiteOpenHelperFactory().create(config).writableDatabase
    }

    // Devuelve las columnas y tipos de la tabla para compararlos con el esquema esperado.
    private fun describeColumns(db: SupportSQLiteDatabase, table: String): List<String> =
        db.query("PRAGMA table_info($table)").use { c ->
            buildList {
                while (c.moveToNext()) {
                   add("${c.getString(1)}|${c.getString(2).uppercase()}|${c.getInt(3)}|${c.getString(4)}|${c.getInt(5)}")
                }
            }.sorted()
        }

    // Devuelve los índices de la tabla para comparar el esquema antiguo y el actualizado.
    private fun describeIndices(db: SupportSQLiteDatabase, table: String): List<String> =
        db.query("PRAGMA index_list($table)").use { c ->
            val rows = buildList {
                while (c.moveToNext()) {
                    if (c.getString(3) == "c") add(c.getString(1) to c.getInt(2)) // solo los creados con CREATE INDEX
                }
            }
            rows.map { (name, unique) ->
                val columns = db.query("PRAGMA index_info($name)").use { info ->
                    buildList { while (info.moveToNext()) add(info.getString(2)) }
                }
                "$name|unique=$unique|$columns"
            }.sorted()
        }

    // Devuelve las claves foráneas que usa la tabla para comprobar sus relaciones.
    private fun describeForeignKeys(db: SupportSQLiteDatabase, table: String): List<String> =
        db.query("PRAGMA foreign_key_list($table)").use { c ->
            buildList {
                while (c.moveToNext()) {
                   add("${c.getString(2)}|${c.getString(3)}|${c.getString(4)}|${c.getString(5)}|${c.getString(6)}")
                }
            }.sorted()
        }
}
