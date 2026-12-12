package com.proyecto.myapplicationtinkuy.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.google.firebase.firestore.FirebaseFirestoreException
import com.proyecto.myapplicationtinkuy.data.auth.AuthRepository
import javax.inject.Inject
import javax.inject.Provider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class SyncWorker(
    context: Context,
    parameters: WorkerParameters,
    private val auth: AuthRepository,
    private val participants: Set<SyncParticipant>,
    private val syncLock: Mutex
) : CoroutineWorker(context, parameters) {
    // Ejecuta la sincronización y decide si el trabajo debe reintentarse.
    override suspend fun doWork(): Result {
        val uid = inputData.getString(UID) ?: return Result.failure()
        return syncLock.withLock { runParticipants(uid) }
    }

    // Sincroniza los componentes de la aplicación para la cuenta actual.
    private suspend fun runParticipants(uid: String): Result = try {
        withTimeout(60_000) {
            var retry = false
            val rejected = mutableListOf<String>()
            // Publica los datos del productor a partir del perfil que acaba de sincronizarse.
            for (participant in participants.sortedBy { it !is ProfileSync }) {
                if (auth.currentUser?.uid != uid) return@withTimeout Result.success()
                try {
                    participant.synchronize(uid)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: FirebaseFirestoreException) {
                    when (e.code) {
                        FirebaseFirestoreException.Code.PERMISSION_DENIED,
                        FirebaseFirestoreException.Code.INVALID_ARGUMENT ->
                            rejected.add(participant.javaClass.simpleName + ":" + e.code.name)
                        else -> retry = true
                    }
                } catch (_: Exception) {
                    retry = true
                }
            }
            when {
                auth.currentUser?.uid != uid -> Result.success()
                retry -> Result.retry()
                rejected.isNotEmpty() -> Result.failure(workDataOf("rejectedSync" to rejected.toTypedArray()))
                else -> Result.success()
            }
        }
    } catch (_: TimeoutCancellationException) {
        Result.retry()
    } catch (e: CancellationException) {
        throw e
    }

    companion object {
        const val UID = "accountUid"
    }
}

internal class SyncWorkerFactory @Inject constructor(
    private val auth: Provider<AuthRepository>,
    private val participants: Provider<Set<@JvmSuppressWildcards SyncParticipant>>
) : WorkerFactory() {
    private val syncLock = Mutex()

    // Construye el trabajador encargado de sincronizar cuando el sistema ejecute la tarea.
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters
    ): ListenableWorker? =
        if (workerClassName == SyncWorker::class.java.name) {
            SyncWorker(appContext, workerParameters, auth.get(), participants.get(), syncLock)
        } else {
            null
        }
}
