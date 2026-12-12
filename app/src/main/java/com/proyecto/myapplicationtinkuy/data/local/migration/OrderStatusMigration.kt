package com.proyecto.myapplicationtinkuy.data.local.migration

import androidx.sqlite.db.SupportSQLiteDatabase

// Convierte los estados antiguos al formato comercial actual.
// Un pedido que estaba en preparación queda como pedido en producción.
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
