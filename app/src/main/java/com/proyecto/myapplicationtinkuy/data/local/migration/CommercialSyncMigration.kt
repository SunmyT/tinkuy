package com.proyecto.myapplicationtinkuy.data.local.migration

import androidx.sqlite.db.SupportSQLiteDatabase

internal fun migrateProductSyncToV13(db: SupportSQLiteDatabase) {
    db.execSQL("ALTER TABLE products ADD COLUMN sync_status TEXT NOT NULL DEFAULT 'SYNCED'")
    db.execSQL("ALTER TABLE products ADD COLUMN write_revision TEXT")
    db.execSQL("ALTER TABLE products ADD COLUMN remote_updated_at INTEGER")
    db.execSQL("ALTER TABLE products ADD COLUMN last_sync_error TEXT")
    db.execSQL("""
        UPDATE products SET sync_status = 'PENDING_CREATE'
        WHERE owner_id != '' AND owner_id != 'unassigned'
    """.trimIndent())
}

internal fun migrateOrderSyncToV13(db: SupportSQLiteDatabase) {
    db.execSQL("ALTER TABLE orders ADD COLUMN last_sync_error TEXT")
}
