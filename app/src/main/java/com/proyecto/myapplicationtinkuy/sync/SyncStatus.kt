package com.proyecto.myapplicationtinkuy.sync

// Indica si el registro local está sincronizado o aún se debe enviar. El estado comercial se guarda por separado.
enum class SyncStatus {
    PENDING_CREATE,
    PENDING_UPDATE,
    PENDING_DELETE,
    SYNCED,
    REMOTE_HISTORY
}
