package com.proyecto.myapplicationtinkuy

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.local.migration.migrateCatalogToV9
import com.proyecto.myapplicationtinkuy.data.local.migration.migrateProductContractToV10
import com.proyecto.myapplicationtinkuy.data.mapper.seedCategories
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Migración 8 -> 9 del catálogo: tabla categories y campos nuevos de products. */
@RunWith(AndroidJUnit4::class)
class CatalogMigrationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun existingProductsKeepTheirDataAndGetTheNewContractFields() {
        val name = "catalog-v8-" + UUID.randomUUID() + ".db"
        try {
            openLegacyDatabase(name).use { db ->
                migrateCatalogToV9(db)

                db.query("SELECT title, unitPrice, category, category_id, owner_id, stock, unit, is_active FROM products ORDER BY id").use { c ->
                    assertEquals(2, c.count)
                    c.moveToNext() // Alpaca
                    assertEquals("Tejido de Alpaca", c.getString(0))
                    assertEquals(85, c.getInt(1))
                    assertEquals("Textiles", c.getString(2))
                    assertEquals("textiles", c.getString(3))
                    assertEquals("unassigned", c.getString(4))
                    assertEquals(20, c.getInt(5))
                    assertEquals("unidad", c.getString(6))
                    assertEquals(1, c.getInt(7))
                    c.moveToNext() // Retablo: no tiene categoría
                    assertEquals(true, c.isNull(2))
                    assertEquals(true, c.isNull(3))
                }
                db.query("SELECT name FROM sqlite_master WHERE name = 'products_stage'").use {
                    assertEquals(0, it.count)
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun productsFollowTheContractWithPriceInCents() {
        val name = "catalog-v8-" + UUID.randomUUID() + ".db"
        try {
            openLegacyDatabase(name).use { db ->
                migrateCatalogToV9(db)
                migrateProductContractToV10(db)

                db.query(
                    "SELECT id, name, price_cents, image_path, category_id, owner_id, stock, unit, is_active, producer, region " +
                        "FROM products ORDER BY id"
                ).use { c ->
                    assertEquals(2, c.count)
                    c.moveToNext() // Alpaca
                    assertEquals("Tejido de Alpaca", c.getString(1))
                    assertEquals(8_500L, c.getLong(2)) // 85 soles
                    assertEquals("Alpaca", c.getString(3))
                    assertEquals("textiles", c.getString(4))
                    assertEquals("unassigned", c.getString(5))
                    assertEquals(20, c.getInt(6))
                    assertEquals("unidad", c.getString(7))
                    assertEquals(1, c.getInt(8))
                    assertEquals("Tejidos Killa", c.getString(9))
                    assertEquals("Cusco", c.getString(10))
                    c.moveToNext() // Retablo
                    assertEquals(12_000L, c.getLong(2))
                    assertEquals(true, c.isNull(4))
                }
                // Ya no existen las columnas viejas.
                db.query("PRAGMA table_info(products)").use { c ->
                    val columns = buildList { while (c.moveToNext()) add(c.getString(1)) }
                    assertEquals(false, "title" in columns || "unitPrice" in columns || "photoName" in columns || "category" in columns)
                }
                db.query("SELECT name FROM sqlite_master WHERE name = 'products_stage'").use {
                    assertEquals(0, it.count)
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun migratedCategoriesAreTheSameOnesTheSeedCreates() {
        val name = "catalog-v8-" + UUID.randomUUID() + ".db"
        try {
            openLegacyDatabase(name).use { db ->
                migrateCatalogToV9(db)
                db.query("SELECT id, name, description, is_active, updated_at FROM categories ORDER BY id").use { c ->
                    val migrated = buildList {
                        while (c.moveToNext()) add(listOf(c.getString(0), c.getString(1), c.getString(2), c.getInt(3) == 1, c.getLong(4)))
                    }
                    val seeded = seedCategories().sortedBy { it.id }
                        .map { listOf(it.id, it.name, it.description, it.isActive, it.updatedAt) }
                    assertEquals(seeded, migrated)
                }
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test
    fun migratedTablesMatchTheOnesRoomCreatesFromTheEntities() {
        val legacyName = "catalog-v8-" + UUID.randomUUID() + ".db"
        val freshName = "catalog-fresh-" + UUID.randomUUID() + ".db"
        val fresh = Room.databaseBuilder(context, AppDatabase::class.java, freshName).build()
        try {
            val expected = fresh.openHelper.writableDatabase
            openLegacyDatabase(legacyName).use { migrated ->
                migrateCatalogToV9(migrated)
                migrateProductContractToV10(migrated)
                com.proyecto.myapplicationtinkuy.data.local.migration.migrateProductSyncToV13(migrated)
                for (table in listOf("products", "categories")) {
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

    /** Base mínima con la tabla products de la versión 8 y datos de ejemplo. */
    private fun openLegacyDatabase(name: String): SupportSQLiteDatabase {
        val callback = object : SupportSQLiteOpenHelper.Callback(8) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE products (
                        id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, producer TEXT NOT NULL,
                        region TEXT NOT NULL, unitPrice INTEGER NOT NULL, category TEXT,
                        description TEXT NOT NULL, photoName TEXT NOT NULL
                    )
                """.trimIndent())
                db.execSQL("INSERT INTO products VALUES ('Alpaca','Tejido de Alpaca','Tejidos Killa','Cusco',85,'Textiles','Prenda','Alpaca')")
                db.execSQL("INSERT INTO products VALUES ('Retablo','Retablo ayacuchano','Artesanía de Huamanga','Ayacucho',120,NULL,'Retablo','Retablo')")
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val config = SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(callback).build()
        return FrameworkSQLiteOpenHelperFactory().create(config).writableDatabase
    }

    private fun describeColumns(db: SupportSQLiteDatabase, table: String): List<String> =
        db.query("PRAGMA table_info($table)").use { c ->
            buildList {
                while (c.moveToNext()) {
                    // nombre | tipo | not null | valor por defecto | posición en la clave primaria
                    add("${c.getString(1)}|${c.getString(2).uppercase()}|${c.getInt(3)}|${c.getString(4)}|${c.getInt(5)}")
                }
            }.sorted()
        }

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

    private fun describeForeignKeys(db: SupportSQLiteDatabase, table: String): List<String> =
        db.query("PRAGMA foreign_key_list($table)").use { c ->
            buildList {
                while (c.moveToNext()) {
                    add("${c.getString(2)}|${c.getString(3)}|${c.getString(4)}|${c.getString(5)}|${c.getString(6)}")
                }
            }.sorted()
        }
}
