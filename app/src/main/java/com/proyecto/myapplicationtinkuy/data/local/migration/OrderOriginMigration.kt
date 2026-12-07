package com.proyecto.myapplicationtinkuy.data.local.migration

import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migración 6 -> 7 de pedidos. Paso 4: el pedido guarda quién compra, a quién se compra y de dónde nace.
 *  - owner_id pasa a buyer_id;
 *  - request_id pasa a source_id y se agrega source_type (CART o PROPOSAL);
 *  - se agrega producer_id. Los pedidos existentes no tienen productor conocido: "unassigned".
 *
 * Las solicitudes que empiezan por "sample-proposal:" venían de una propuesta aceptada; el resto, del carrito.
 * Se recrean las tablas (en vez de ALTER TABLE) para que queden idénticas a las Entity de Room.
 */
internal fun migrateOrderOriginToV7(db: SupportSQLiteDatabase) {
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
            shipping_cents INTEGER NOT NULL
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

    // ORDER BY rowid: se conserva el orden en que se muestran los pedidos.
    db.execSQL("""
        INSERT INTO orders (id, buyer_id, producer_id, source_type, source_id, created_epoch_day, status, shipping_cents)
        SELECT id, owner_id, 'unassigned',
               CASE WHEN request_id LIKE 'sample-proposal:%' THEN 'PROPOSAL' ELSE 'CART' END,
               request_id, created_epoch_day, status, shipping_cents
        FROM orders_stage ORDER BY rowid
    """.trimIndent())
    db.execSQL("""
        INSERT INTO order_items (order_id, position, product_id, quantity, product_name, unit_price_cents)
        SELECT order_id, position, product_id, quantity, product_name, unit_price_cents
        FROM order_items_stage
    """.trimIndent())

    db.execSQL("DROP TABLE orders_stage")
    db.execSQL("DROP TABLE order_items_stage")
}
