package com.proyecto.myapplicationtinkuy.data.local.migration

import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Migración 4 -> 5 de pedidos. Paso 2: los estados pasan de Pending/InProgress/Delivered
 * a los nombres del contrato del equipo. Solo cambian valores; el esquema de las tablas no cambia.
 * Un pedido "InProgress" ya estaba en preparación, así que equivale a IN_PRODUCTION.
 */
internal fun migrateOrderStatusesToV5(db: SupportSQLiteDatabase) {
    db.execSQL(
        """
        UPDATE orders SET status = CASE status
            WHEN 'Pending' THEN 'PENDING'
            WHEN 'InProgress' THEN 'IN_PRODUCTION'
            WHEN 'Delivered' THEN 'DELIVERED'
            ELSE status
        END
        """.trimIndent()
    )
}
