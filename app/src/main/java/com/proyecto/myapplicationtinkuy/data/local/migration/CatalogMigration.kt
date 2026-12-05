package com.proyecto.myapplicationtinkuy.data.local.migration

import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migración 8 -> 9 del catálogo. Paso 1 de la tarea de Ana:
 *  - nueva tabla categories (id, name, description, is_active, updated_at) con las tres categorías actuales;
 *  - products gana owner_id, category_id, stock, unit e is_active (campos del contrato de Firestore).
 *
 * Los productos existentes quedan sin productor ("unassigned"), con stock 20 y unidad "unidad" (los valores
 * que el catálogo de ejemplo ya mostraba) y activos. category_id sale del nombre de categoría actual.
 * Se recrea products (en vez de ALTER TABLE ADD COLUMN) para que quede idéntica a la Entity, sin valores
 * por defecto. Ninguna otra tabla tiene claves foráneas hacia products.
 */
internal fun migrateCatalogToV9(db: SupportSQLiteDatabase) {
    db.execSQL("""
        CREATE TABLE categories (
            id TEXT NOT NULL PRIMARY KEY,
            name TEXT NOT NULL,
            description TEXT NOT NULL,
            is_active INTEGER NOT NULL,
            updated_at INTEGER NOT NULL
        )
    """.trimIndent())
    // Deben coincidir con seedCategories() (data/mapper/CategoryMapper.kt).
    db.execSQL("""
        INSERT INTO categories (id, name, description, is_active, updated_at) VALUES
            ('textiles', 'Textiles', 'Productos de textiles', 1, 0),
            ('ceramics', 'Cerámica', 'Productos de cerámica', 1, 0),
            ('food', 'Alimentos', 'Productos de alimentos', 1, 0)
    """.trimIndent())

    db.execSQL("CREATE TABLE products_stage AS SELECT * FROM products")
    db.execSQL("DROP TABLE products")
    db.execSQL("""
        CREATE TABLE products (
            id TEXT NOT NULL PRIMARY KEY,
            title TEXT NOT NULL,
            producer TEXT NOT NULL,
            region TEXT NOT NULL,
            unitPrice INTEGER NOT NULL,
            category TEXT,
            description TEXT NOT NULL,
            photoName TEXT NOT NULL,
            owner_id TEXT NOT NULL,
            category_id TEXT,
            stock INTEGER NOT NULL,
            unit TEXT NOT NULL,
            is_active INTEGER NOT NULL
        )
    """.trimIndent())
    db.execSQL("""
        INSERT INTO products (id, title, producer, region, unitPrice, category, description, photoName,
                              owner_id, category_id, stock, unit, is_active)
        SELECT id, title, producer, region, unitPrice, category, description, photoName,
               'unassigned', lower(category), 20, 'unidad', 1
        FROM products_stage
    """.trimIndent())
    db.execSQL("DROP TABLE products_stage")
}
