package com.proyecto.myapplicationtinkuy.data.local.migration

import androidx.sqlite.db.SupportSQLiteDatabase

// Crea la tabla local que conserva las propuestas comerciales.
internal fun createProposalsTable(db: SupportSQLiteDatabase) {
    db.execSQL(
        """
        CREATE TABLE IF NOT EXISTS proposals (
            id TEXT NOT NULL PRIMARY KEY,
            request_id TEXT NOT NULL,
            buyer_id TEXT NOT NULL,
            producer_id TEXT NOT NULL,
            unit_price_cents INTEGER NOT NULL,
            total_cents INTEGER NOT NULL,
            estimated_days INTEGER NOT NULL,
            valid_until TEXT NOT NULL,
            status TEXT NOT NULL,
            created_at INTEGER NOT NULL,
            updated_at INTEGER NOT NULL,
            sync_status TEXT NOT NULL,
            last_sync_error TEXT
        )
        """.trimIndent()
    )
    db.execSQL("CREATE INDEX IF NOT EXISTS index_proposals_request_id ON proposals (request_id)")
    db.execSQL("CREATE INDEX IF NOT EXISTS index_proposals_buyer_id ON proposals (buyer_id)")
    db.execSQL("CREATE INDEX IF NOT EXISTS index_proposals_producer_id ON proposals (producer_id)")
}