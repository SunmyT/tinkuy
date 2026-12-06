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
                for (participant in participants) {
                    if (auth.currentUser?.uid != uid) return@withTimeout Result.success()
                    participant.synchronize(uid)
                }
                Result.success()
            }
        } catch (_: TimeoutCancellationException) {
            Result.retry()
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            when (e.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED,
                FirebaseFirestoreException.Code.INVALID_ARGUMENT -> Result.failure()
                else -> Result.retry()
            }
        } catch (_: Exception) {
            if (auth.currentUser?.uid == uid) Result.retry() else Result.success()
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
