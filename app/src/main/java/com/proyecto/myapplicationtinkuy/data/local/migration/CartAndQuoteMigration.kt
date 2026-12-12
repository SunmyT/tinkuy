package com.proyecto.myapplicationtinkuy.data.local.migration

import androidx.sqlite.db.SupportSQLiteDatabase

// Integra las tablas de carrito, cotizaciones y propuestas del esquema anterior.
internal fun migrateCartAndQuotesToV12(db: SupportSQLiteDatabase) {
    db.execSQL("ALTER TABLE cart_items ADD COLUMN id TEXT NOT NULL DEFAULT ''")
    db.execSQL("ALTER TABLE cart_items ADD COLUMN updated_at INTEGER NOT NULL DEFAULT 0")
    db.execSQL("ALTER TABLE cart_items ADD COLUMN sync_status TEXT NOT NULL DEFAULT 'PENDING_CREATE'")
    db.query("SELECT owner_id, product_id FROM cart_items").use { rows ->
        while (rows.moveToNext()) {
            db.execSQL(
                "UPDATE cart_items SET id = ? WHERE owner_id = ? AND product_id = ?",
                arrayOf(java.util.UUID.randomUUID().toString(), rows.getString(0), rows.getString(1))
            )
        }
    }
    db.execSQL("ALTER TABLE quotes ADD COLUMN producer_id TEXT NOT NULL DEFAULT ''")
    db.execSQL("ALTER TABLE quotes ADD COLUMN status TEXT NOT NULL DEFAULT 'PENDING'")
    db.execSQL("ALTER TABLE quotes ADD COLUMN updated_at INTEGER NOT NULL DEFAULT 0")
    db.execSQL("ALTER TABLE quotes ADD COLUMN sync_status TEXT NOT NULL DEFAULT 'PENDING_CREATE'")
    db.execSQL("UPDATE quotes SET updated_at = created_at_millis")
    db.execSQL("UPDATE quotes SET producer_id = COALESCE((SELECT owner_id FROM products WHERE id = quotes.product_id AND owner_id != 'unassigned'), '')")
    db.execSQL("""
        UPDATE orders
        SET source_type = 'PROPOSAL', source_id = substr(source_id, 10),
            producer_id = (SELECT p.producer_id FROM proposals p WHERE p.id = substr(orders.source_id, 10))
        WHERE source_type = 'CART' AND substr(source_id, 1, 9) = 'proposal:'
          AND EXISTS (SELECT 1 FROM proposals p
                      WHERE p.id = substr(orders.source_id, 10) AND p.buyer_id = orders.buyer_id)
          AND NOT EXISTS (SELECT 1 FROM orders o WHERE o.buyer_id = orders.buyer_id
                          AND o.source_type = 'PROPOSAL' AND o.source_id = substr(orders.source_id, 10))
    """.trimIndent())
}
