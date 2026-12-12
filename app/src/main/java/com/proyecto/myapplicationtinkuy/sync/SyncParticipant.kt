package com.proyecto.myapplicationtinkuy.sync

// Define la sincronización que cada módulo ejecuta para la cuenta autenticada.
internal fun interface SyncParticipant {
    // Envía los cambios pendientes y recupera los datos remotos de la cuenta indicada.
    suspend fun synchronize(uid: String)
}
