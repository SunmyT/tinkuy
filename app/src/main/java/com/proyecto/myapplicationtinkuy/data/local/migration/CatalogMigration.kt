package com.proyecto.myapplicationtinkuy.data.local.migration

import androidx.sqlite.db.SupportSQLiteDatabase

// Agrega las categorías y los datos de catálogo al migrar a Room 9.
// Los productos antiguos quedan sin productor asignado y conservan los valores de stock y unidad de ese esquema.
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
    // Conserva las categorías de este esquema para que los productos migrados mantengan sus referencias.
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
