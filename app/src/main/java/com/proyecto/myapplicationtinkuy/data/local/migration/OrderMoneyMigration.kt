package com.proyecto.myapplicationtinkuy.data.local.migration

import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migración 5 -> 6 de pedidos. Paso 3:
 *  - cada línea guarda una copia histórica del nombre del producto (product_name);
 *  - los precios y el envío pasan de soles a céntimos (unit_price_cents, shipping_cents).
 *
 * El nombre se toma del catálogo actual (tabla products); si el producto ya no existe se usa su id.
 * Se recrean las tablas (en vez de ALTER TABLE) para que queden idénticas a las Entity de Room.
 */
internal fun migrateOrderMoneyToV6(db: SupportSQLiteDatabase) {
    db.execSQL("CREATE TABLE orders_stage AS SELECT * FROM orders ORDER BY rowid")
    db.execSQL("CREATE TABLE order_items_stage AS SELECT * FROM order_items")

    db.execSQL("DROP TABLE order_items")
    db.execSQL("DROP TABLE orders")

    // Deben coincidir exactamente con las Entity de OrderEntity.kt.
    db.execSQL("""
        CREATE TABLE orders (
            id TEXT NOT NULL PRIMARY KEY,
            owner_id TEXT NOT NULL,
            request_id TEXT NOT NULL,
            created_epoch_day INTEGER NOT NULL,
            status TEXT NOT NULL,
            shipping_cents INTEGER NOT NULL
        )
    """.trimIndent())
    db.execSQL("CREATE UNIQUE INDEX index_orders_owner_id_request_id ON orders (owner_id, request_id)")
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

    // ORDER BY rowid: se conserva el orden en que se muestran los pedidos.
    db.execSQL("""
        INSERT INTO orders (id, owner_id, request_id, created_epoch_day, status, shipping_cents)
        SELECT id, owner_id, request_id, created_epoch_day, status, shipping * 100
        FROM orders_stage ORDER BY rowid
    """.trimIndent())
    db.execSQL("""
        INSERT INTO order_items (order_id, position, product_id, quantity, product_name, unit_price_cents)
        SELECT i.order_id, i.position, i.product_id, i.quantity,
               COALESCE((SELECT p.title FROM products p WHERE p.id = i.product_id), i.product_id),
               i.unit_price * 100
        FROM order_items_stage i
    """.trimIndent())

    db.execSQL("DROP TABLE orders_stage")
    db.execSQL("DROP TABLE order_items_stage")
}
