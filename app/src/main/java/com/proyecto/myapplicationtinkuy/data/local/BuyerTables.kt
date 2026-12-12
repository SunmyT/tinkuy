package com.proyecto.myapplicationtinkuy.data.local

import androidx.sqlite.db.SupportSQLiteDatabase

// Crea las tablas locales de perfiles, favoritos y preferencias del comprador.
internal fun createBuyerTables(db: SupportSQLiteDatabase) {
    db.execSQL("""
        CREATE TABLE IF NOT EXISTS buyer_profiles (
            owner_id TEXT NOT NULL PRIMARY KEY,
            name TEXT NOT NULL,
            phone TEXT NOT NULL,
            department TEXT NOT NULL,
            province TEXT NOT NULL,
            district TEXT NOT NULL
        )
    """.trimIndent())
    db.execSQL("""
        CREATE TABLE IF NOT EXISTS favorites (
            owner_id TEXT NOT NULL,
            product_id TEXT NOT NULL,
            PRIMARY KEY(owner_id, product_id)
        )
    """.trimIndent())
    db.execSQL("""
        CREATE TABLE IF NOT EXISTS dismissed_proposals (
            owner_id TEXT NOT NULL,
            proposal_id TEXT NOT NULL,
            PRIMARY KEY(owner_id, proposal_id)
        )
    """.trimIndent())
}
