package com.proyecto.myapplicationtinkuy.data.local.migration

import androidx.sqlite.db.SupportSQLiteDatabase

// Adapta las columnas del catálogo y convierte los precios enteros de soles a céntimos.
// Usa la referencia de categoría del esquema anterior y conserva el registro de cada producto.
internal fun migrateProductContractToV10(db: SupportSQLiteDatabase) {
    // Copia primero los datos para adaptar las columnas sin perder los productos.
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
