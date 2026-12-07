package com.proyecto.myapplicationtinkuy.data.local.migration

import androidx.sqlite.db.SupportSQLiteDatabase
import java.util.UUID

/**
 * Migración 3 -> 4 de pedidos. Paso 1: el ID del pedido pasa de Int a UUID String.
 *
 * Se conservan todos los pedidos y la relación con sus líneas (tabla de equivalencias old_id -> new_id)
 * y el orden en que se muestran. No se usa ALTER TABLE ... RENAME (su efecto sobre las claves foráneas
 * cambia entre versiones de SQLite en Android): se copian los datos a tablas de paso, se recrean las
 * tablas finales y se vuelve a cargar. No hay fallbackToDestructiveMigration.
 *
 * Los siguientes pasos del módulo de pedidos agregan más columnas a esta misma migración.
 */
internal fun migrateOrdersToV4(db: SupportSQLiteDatabase) {
    db.execSQL("CREATE TABLE order_id_map (old_id INTEGER NOT NULL PRIMARY KEY, new_id TEXT NOT NULL)")
    db.query("SELECT id FROM orders").use { cursor ->
        while (cursor.moveToNext()) {
            db.execSQL(
                "INSERT INTO order_id_map (old_id, new_id) VALUES (?, ?)",
                arrayOf<Any?>(cursor.getLong(0), UUID.randomUUID().toString())
            )
        }
    }

    db.execSQL("""
        CREATE TABLE orders_stage AS
        SELECT m.new_id AS id, o.owner_id AS owner_id, o.request_id AS request_id,
               o.created_epoch_day AS created_epoch_day, o.status AS status, o.shipping AS shipping,
               o.id AS old_id
        FROM orders o JOIN order_id_map m ON m.old_id = o.id
    """.trimIndent())
    db.execSQL("""
        CREATE TABLE order_items_stage AS
        SELECT m.new_id AS order_id, i.position AS position, i.product_id AS product_id,
               i.quantity AS quantity, i.unit_price AS unit_price
        FROM order_items i JOIN order_id_map m ON m.old_id = i.order_id
    """.trimIndent())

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
            shipping INTEGER NOT NULL
        )
    """.trimIndent())
    db.execSQL("CREATE UNIQUE INDEX index_orders_owner_id_request_id ON orders (owner_id, request_id)")
    db.execSQL("""
        CREATE TABLE order_items (
            order_id TEXT NOT NULL,
            position INTEGER NOT NULL,
            product_id TEXT NOT NULL,
            quantity INTEGER NOT NULL,
            unit_price INTEGER NOT NULL,
            PRIMARY KEY(order_id, position),
            FOREIGN KEY(order_id) REFERENCES orders(id) ON UPDATE NO ACTION ON DELETE CASCADE
        )
    """.trimIndent())

    // ORDER BY old_id: los pedidos más nuevos quedan con rowid mayor (la lista ordena por rowid).
    db.execSQL("""
        INSERT INTO orders (id, owner_id, request_id, created_epoch_day, status, shipping)
        SELECT id, owner_id, request_id, created_epoch_day, status, shipping
        FROM orders_stage ORDER BY old_id
    """.trimIndent())
    db.execSQL("""
        INSERT INTO order_items (order_id, position, product_id, quantity, unit_price)
        SELECT order_id, position, product_id, quantity, unit_price FROM order_items_stage
    """.trimIndent())

    db.execSQL("DROP TABLE orders_stage")
    db.execSQL("DROP TABLE order_items_stage")
    db.execSQL("DROP TABLE order_id_map")
}
