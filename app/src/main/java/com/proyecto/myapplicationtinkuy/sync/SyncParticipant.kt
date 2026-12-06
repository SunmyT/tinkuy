package com.proyecto.myapplicationtinkuy.sync

/** A repository participant syncs only the supplied authenticated account. */
internal fun interface SyncParticipant {
    suspend fun synchronize(uid: String)
}
