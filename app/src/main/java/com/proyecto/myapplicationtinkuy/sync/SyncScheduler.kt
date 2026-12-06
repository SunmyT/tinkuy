package com.proyecto.myapplicationtinkuy.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject

internal class SyncScheduler @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    private val manager get() = WorkManager.getInstance(context)

    fun enqueue(uid: String) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(network)
            .setInputData(workDataOf(SyncWorker.UID to uid))
            .build()
        manager.enqueueUniqueWork("account-sync:$uid", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    fun resume(uid: String) {
        val recovery = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(network)
            .setInputData(workDataOf(SyncWorker.UID to uid))
            .build()
        manager.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, recovery)
        enqueue(uid)
    }

    fun stopRecovery() {
        manager.cancelUniqueWork(PERIODIC)
    }

    private companion object {
        const val PERIODIC = "account-sync-recovery"
    }
}
