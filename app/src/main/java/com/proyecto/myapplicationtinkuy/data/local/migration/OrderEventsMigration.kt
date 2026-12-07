package com.proyecto.myapplicationtinkuy.data.local.migration

import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migración 7 -> 8 de pedidos. Paso 5:
 *  - orders gana sync_status (estado técnico de sincronización, separado del estado comercial);
 *    los pedidos existentes nunca estuvieron en Firestore, así que quedan PENDING_CREATE;
 *  - nueva tabla order_events con el historial de cambios de estado. Cada pedido existente recibe un
 *    evento inicial (from_status NULL) con su estado actual, hecho por el comprador, porque el historial
 *    anterior no se guardaba.
 *
 * Se recrea orders (en vez de ALTER TABLE ADD COLUMN) para que quede idéntica a la Entity de Room.
 */
internal fun migrateOrderEventsToV8(db: SupportSQLiteDatabase) {
    db.execSQL("CREATE TABLE orders_stage AS SELECT * FROM orders ORDER BY rowid")
    db.execSQL("CREATE TABLE order_items_stage AS SELECT * FROM order_items")

    db.execSQL("DROP TABLE order_items")
    db.execSQL("DROP TABLE orders")

    // Deben coincidir exactamente con las Entity de OrderEntity.kt.
    db.execSQL("""
        CREATE TABLE orders (
            id TEXT NOT NULL PRIMARY KEY,
            buyer_id TEXT NOT NULL,
            producer_id TEXT NOT NULL,
            source_type TEXT NOT NULL,
            source_id TEXT NOT NULL,
            created_epoch_day INTEGER NOT NULL,
            status TEXT NOT NULL,
            shipping_cents INTEGER NOT NULL,
            sync_status TEXT NOT NULL
        )
    """.trimIndent())
    db.execSQL("CREATE UNIQUE INDEX index_orders_buyer_id_source_type_source_id ON orders (buyer_id, source_type, source_id)")
    db.execSQL("""
        CREATE TABLE order_items (
            order_id TEXT NOT NULL,
            position INTEGER NOT NULL,
            product_id TEXT NOT NULL,
            quantity INTEGER NOT NULL,
            product_name TEXT NOT NULL,
            unit_price_cents INTEGER NOT NULL,
            PRIMARY KEY(order_id, position),
            FOREIGN KEY(order_id) REFERENCES orders(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
    """.trimIndent())
    db.execSQL("""
        CREATE TABLE order_events (
            id TEXT NOT NULL PRIMARY KEY,
            order_id TEXT NOT NULL,
            from_status TEXT,
            to_status TEXT NOT NULL,
            actor_id TEXT NOT NULL,
            created_at INTEGER NOT NULL,
            FOREIGN KEY(order_id) REFERENCES orders(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
    """.trimIndent())
    db.execSQL("CREATE INDEX index_order_events_order_id ON order_events (order_id)")

    // ORDER BY rowid: se conserva el orden en que se muestran los pedidos.
    db.execSQL("""
        INSERT INTO orders (id, buyer_id, producer_id, source_type, source_id, created_epoch_day, status, shipping_cents, sync_status)
        SELECT id, buyer_id, producer_id, source_type, source_id, created_epoch_day, status, shipping_cents, 'PENDING_CREATE'
        FROM orders_stage ORDER BY rowid
    """.trimIndent())
    db.execSQL("""
        INSERT INTO order_items (order_id, position, product_id, quantity, product_name, unit_price_cents)
        SELECT order_id, position, product_id, quantity, product_name, unit_price_cents
        FROM order_items_stage
    """.trimIndent())
    // Evento inicial por pedido, con un identificador aleatorio en formato UUID v4.
    db.execSQL("""
        INSERT INTO order_events (id, order_id, from_status, to_status, actor_id, created_at)
        SELECT lower(substr(h, 1, 8) || '-' || substr(h, 9, 4) || '-4' || substr(h, 14, 3) || '-' ||
                     substr('89ab', abs(random()) % 4 + 1, 1) || substr(h, 18, 3) || '-' || substr(h, 21, 12)),
               id, NULL, status, buyer_id, created_epoch_day * 86400000
        FROM (SELECT hex(randomblob(16)) AS h, * FROM orders_stage)
    """.trimIndent())

    db.execSQL("DROP TABLE orders_stage")
    db.execSQL("DROP TABLE order_items_stage")
}
