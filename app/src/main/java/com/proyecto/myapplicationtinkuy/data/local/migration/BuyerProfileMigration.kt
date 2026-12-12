package com.proyecto.myapplicationtinkuy.data.local.migration

import androidx.sqlite.db.SupportSQLiteDatabase

// Migra los perfiles y sus preferencias conservando la cuenta propietaria.
internal fun migrateBuyerProfiles(db: SupportSQLiteDatabase) {
    db.execSQL("ALTER TABLE buyer_profiles ADD COLUMN names TEXT")
    db.execSQL("ALTER TABLE buyer_profiles ADD COLUMN surnames TEXT")
    db.execSQL("ALTER TABLE buyer_profiles ADD COLUMN email TEXT")
    db.execSQL("ALTER TABLE buyer_profiles ADD COLUMN photo_path TEXT")
    db.execSQL("ALTER TABLE buyer_profiles ADD COLUMN created_at INTEGER")
    db.execSQL("ALTER TABLE buyer_profiles ADD COLUMN updated_at INTEGER")
    db.execSQL("ALTER TABLE buyer_profiles ADD COLUMN sync_status TEXT")
    db.execSQL("ALTER TABLE buyer_profiles ADD COLUMN revision TEXT")
}
