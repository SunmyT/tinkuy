package com.proyecto.myapplicationtinkuy.sync

import com.proyecto.myapplicationtinkuy.data.auth.AuthRepository
import com.proyecto.myapplicationtinkuy.data.remote.UserProfileRemoteDataSource
import com.proyecto.myapplicationtinkuy.data.repository.RoomBuyerRepository
import com.proyecto.myapplicationtinkuy.model.buyer.BuyerProfile
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Singleton
internal class ProfileSync @Inject constructor(
    private val auth: AuthRepository,
    private val profiles: RoomBuyerRepository,
    private val remote: UserProfileRemoteDataSource
) : SyncParticipant {
    private val mutex = Mutex()

    override suspend fun synchronize(uid: String) = mutex.withLock {
        val user = auth.currentUser?.takeIf { it.uid == uid } ?: return@withLock
        val server = remote.fetch(uid)
        if (auth.currentUser?.uid != uid) return@withLock
        if (server != null) {
            profiles.acceptRemote(server)
        } else {
            profiles.prepareLegacyProfile(uid)
            if (user.emailVerified && profiles.syncCandidate(uid) == null) {
                profiles.createProfile(uid, BuyerProfile(name = user.name.orEmpty(), email = user.email), enqueue = false)
            }
        }
        val candidate = profiles.syncCandidate(uid) ?: return@withLock
        val revision = candidate.revision ?: return@withLock
        if (auth.currentUser?.uid != uid) return@withLock
        remote.save(candidate)
        // The transaction already confirmed this revision, even if a later read fails.
        profiles.acknowledge(uid, revision)
        if (auth.currentUser?.uid == uid) {
            remote.fetch(uid)?.let { profiles.acceptRemote(it) }
        }
    }

    suspend fun observe(uid: String) {
        remote.observe(uid)
            .catch { /* El trabajo periódico reintenta la lectura remota. */ }
            .collect { remoteProfile ->
                if (auth.currentUser?.uid == uid) profiles.acceptRemote(remoteProfile)
            }
    }
}
