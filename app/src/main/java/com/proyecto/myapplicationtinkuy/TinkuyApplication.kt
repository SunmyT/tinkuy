package com.proyecto.myapplicationtinkuy

import android.app.Application
import androidx.work.Configuration
import com.proyecto.myapplicationtinkuy.data.auth.AuthRepository
import com.proyecto.myapplicationtinkuy.sync.ProfileSync
import com.proyecto.myapplicationtinkuy.sync.SyncScheduler
import com.proyecto.myapplicationtinkuy.sync.SyncWorkerFactory
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import javax.inject.Provider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@HiltAndroidApp
class TinkuyApplication : Application(), Configuration.Provider {
    @Inject internal lateinit var workerFactory: SyncWorkerFactory
    @Inject internal lateinit var auth: AuthRepository
    @Inject internal lateinit var scheduler: SyncScheduler
    @Inject internal lateinit var profileSync: Provider<ProfileSync>

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    // Inicializa el componente cuando Android lo crea.
    override fun onCreate() {
        super.onCreate()
        scope.launch {
            auth.session.map { it?.uid }.distinctUntilChanged().collectLatest { uid ->
                if (uid == null) {
                    scheduler.stopRecovery()
                } else {
                    scheduler.resume(uid)
                    profileSync.get().observe(uid)
                }
            }
        }
    }
}
