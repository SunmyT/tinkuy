package com.proyecto.myapplicationtinkuy.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(
    tableName = "quotes",
    primaryKeys = ["owner_id", "request_id"],
    indices = [Index(value = ["owner_id", "created_at_millis"])]
)
data class QuoteEntity(
    @ColumnInfo(name = "owner_id") val ownerId: String,
    @ColumnInfo(name = "request_id") val requestId: String,
    @ColumnInfo(name = "product_id") val productId: String,
    @ColumnInfo(name = "product_title") val title: String,
    val producer: String,
    val quantity: Int,
    val note: String,
    @ColumnInfo(name = "created_at_millis") val createdAtMillis: Long,
    @ColumnInfo(name = "producer_id", defaultValue = "''") val producerId: String = "",
    @ColumnInfo(defaultValue = "'PENDING'") val status: String = "PENDING",
    @ColumnInfo(name = "updated_at", defaultValue = "0") val updatedAt: Long = 0,
    @ColumnInfo(name = "sync_status", defaultValue = "'PENDING_CREATE'") val syncStatus: String = "PENDING_CREATE"
)

// Crea la tabla local que guarda las solicitudes de cotización.
internal fun createQuotesTable(db: SupportSQLiteDatabase) {
    db.execSQL(
        """
        CREATE TABLE IF NOT EXISTS quotes (
            owner_id TEXT NOT NULL,
            request_id TEXT NOT NULL,
            product_id TEXT NOT NULL,
            product_title TEXT NOT NULL,
            producer TEXT NOT NULL,
            quantity INTEGER NOT NULL,
            note TEXT NOT NULL,
            created_at_millis INTEGER NOT NULL,
            PRIMARY KEY(owner_id, request_id)
        )
        """.trimIndent()
    )
    db.execSQL(
        "CREATE INDEX IF NOT EXISTS index_quotes_owner_id_created_at_millis ON quotes (owner_id, created_at_millis)"
    )
}
