package com.proyecto.myapplicationtinkuy.data.local.migration

import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migración 9 -> 10 del catálogo. Paso 2 de la tarea de Ana: products sigue el contrato de Firestore.
 *  - title -> name, photoName -> image_path;
 *  - unitPrice (soles enteros) -> price_cents (céntimos, Long);
 *  - se elimina la columna category (el nombre); queda category_id, creada en la migración 8 -> 9.
 *
 * Se recrea products (en vez de ALTER TABLE RENAME/DROP COLUMN, cuyo soporte cambia entre versiones de
 * SQLite en Android) para que quede idéntica a la Entity. Ninguna otra tabla tiene claves foráneas hacia products.
 */
internal fun migrateProductContractToV10(db: SupportSQLiteDatabase) {
    db.execSQL("CREATE TABLE products_stage AS SELECT * FROM products")
    db.execSQL("DROP TABLE products")
    db.execSQL("""
        CREATE TABLE products (
            id TEXT NOT NULL PRIMARY KEY,
            owner_id TEXT NOT NULL,
            category_id TEXT,
            name TEXT NOT NULL,
            description TEXT NOT NULL,
            price_cents INTEGER NOT NULL,
            stock INTEGER NOT NULL,
            unit TEXT NOT NULL,
            image_path TEXT NOT NULL,
            is_active INTEGER NOT NULL,
            producer TEXT NOT NULL,
            region TEXT NOT NULL
        )
    """.trimIndent())
    db.execSQL("""
        INSERT INTO products (id, owner_id, category_id, name, description, price_cents, stock, unit,
                              image_path, is_active, producer, region)
        SELECT id, owner_id, category_id, title, description, unitPrice * 100, stock, unit,
               photoName, is_active, producer, region
        FROM products_stage
    """.trimIndent())
    db.execSQL("DROP TABLE products_stage")
}
