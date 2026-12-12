package com.proyecto.myapplicationtinkuy.data.local.migration

import androidx.sqlite.db.SupportSQLiteDatabase

// Traslada los carritos y sus líneas al esquema de Room de la versión 3.
internal fun migrateCartToV3(db: SupportSQLiteDatabase) {
    db.execSQL("""
        CREATE TABLE IF NOT EXISTS carts (
            owner_id TEXT NOT NULL PRIMARY KEY,
            checkout_id TEXT NOT NULL
        )
    """.trimIndent())
    db.execSQL("""
        CREATE TABLE IF NOT EXISTS cart_items (
            owner_id TEXT NOT NULL,
            product_id TEXT NOT NULL,
            quantity INTEGER NOT NULL,
            PRIMARY KEY(owner_id, product_id),
            FOREIGN KEY(owner_id) REFERENCES carts(owner_id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
    """.trimIndent())
}
