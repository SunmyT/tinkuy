package com.proyecto.myapplicationtinkuy.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import com.google.firebase.firestore.FirebaseFirestoreException
import com.proyecto.myapplicationtinkuy.data.auth.AuthRepository
import javax.inject.Inject
import javax.inject.Provider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

internal class SyncWorker(
    context: Context,
    parameters: WorkerParameters,
    private val auth: AuthRepository,
    private val participants: Set<SyncParticipant>
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val uid = inputData.getString(UID) ?: return Result.failure()
        return try {
            withTimeout(60_000) {
                var retry = false
                var rejected = false
                for (participant in participants) {
                    if (auth.currentUser?.uid != uid) return@withTimeout Result.success()
                    try {
                        participant.synchronize(uid)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: FirebaseFirestoreException) {
                        when (e.code) {
                            FirebaseFirestoreException.Code.PERMISSION_DENIED,
                            FirebaseFirestoreException.Code.INVALID_ARGUMENT -> rejected = true
                            else -> retry = true
                        }
                    } catch (_: Exception) {
                        retry = true
                    }
                }
                when {
                    auth.currentUser?.uid != uid -> Result.success()
                    retry -> Result.retry()
                    rejected -> Result.failure()
                    else -> Result.success()
                }
            }
        } catch (_: TimeoutCancellationException) {
            Result.retry()
        } catch (e: CancellationException) {
            throw e
        }
    }

    companion object {
        const val UID = "accountUid"
    }
}

internal class SyncWorkerFactory @Inject constructor(
    private val auth: Provider<AuthRepository>,
    private val participants: Provider<Set<@JvmSuppressWildcards SyncParticipant>>
) : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters
    ): ListenableWorker? =
        if (workerClassName == SyncWorker::class.java.name) {
            SyncWorker(appContext, workerParameters, auth.get(), participants.get())
        } else {
            null
        }
}
