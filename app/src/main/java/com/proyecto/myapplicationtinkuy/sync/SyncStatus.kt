package com.proyecto.myapplicationtinkuy.sync

/**
 * Estado técnico de sincronización de un registro local (manual técnico, sección 8.1).
 * No es el estado comercial: un pedido puede estar PENDING (comercial) y PENDING_CREATE (sync).
 *
 * COORDINAR con Alejandra: este es el archivo que el manual reserva para `sync/SyncStatus.kt`.
 * Si ella ya lo creó en su rama, conservar el suyo y borrar este.
 */
enum class SyncStatus {
    PENDING_CREATE,
    PENDING_UPDATE,
    PENDING_DELETE,
    SYNCED,
    REMOTE_HISTORY
}
