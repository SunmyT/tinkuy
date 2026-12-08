package com.proyecto.myapplicationtinkuy.di

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.proyecto.myapplicationtinkuy.BuildConfig
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.proyecto.myapplicationtinkuy.data.MarketplaceRepositories
import com.proyecto.myapplicationtinkuy.data.auth.AuthRepository
import com.proyecto.myapplicationtinkuy.data.auth.FirebaseAuthRepository
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.repository.BuyerRepository
import com.proyecto.myapplicationtinkuy.data.repository.RoomBuyerRepository
import com.proyecto.myapplicationtinkuy.data.remote.StockAdjustmentsRemote
import com.proyecto.myapplicationtinkuy.sync.ProfileSync
import com.proyecto.myapplicationtinkuy.sync.SyncParticipant
import com.proyecto.myapplicationtinkuy.sync.SyncScheduler
import com.proyecto.myapplicationtinkuy.sync.SunmySync
import com.proyecto.myapplicationtinkuy.sync.CatalogSync
import com.proyecto.myapplicationtinkuy.sync.OrderSync
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
internal object AppModule {
    @Provides @Singleton
    fun database(@ApplicationContext context: Context): AppDatabase = AppDatabase.get(context)

    @Provides @Singleton
    fun firebaseApp(@ApplicationContext context: Context): FirebaseApp =
        if (!BuildConfig.FIREBASE_EMULATORS) FirebaseApp.getInstance()
        else FirebaseApp.initializeApp(
            context,
            FirebaseOptions.Builder().setProjectId("demo-tinkuy-integration")
                .setApplicationId("1:1234567890:android:demo")
                .setApiKey("demo-only")
                .build(),
            "tinkuy-emulator"
        )

    @Provides @Singleton
    fun firebaseAuth(app: FirebaseApp): FirebaseAuth = FirebaseAuth.getInstance(app).apply {
        if (BuildConfig.FIREBASE_EMULATORS) useEmulator(BuildConfig.FIREBASE_EMULATOR_HOST, 9099)
    }

    @Provides @Singleton
    fun firestore(app: FirebaseApp): FirebaseFirestore = FirebaseFirestore.getInstance(app).apply {
        if (BuildConfig.FIREBASE_EMULATORS) useEmulator(BuildConfig.FIREBASE_EMULATOR_HOST, 8080)
    }

    @Provides @Singleton
    fun auth(firebaseAuth: FirebaseAuth): AuthRepository = FirebaseAuthRepository(firebaseAuth)

    @Provides @Singleton
    fun roomBuyer(database: AppDatabase, scheduler: SyncScheduler) =
        RoomBuyerRepository(database.buyerDao(), scheduler)

    @Provides
    fun buyer(repository: RoomBuyerRepository): BuyerRepository = repository

    @Provides @IntoSet
    fun profileSync(sync: ProfileSync): SyncParticipant = sync

    @Provides @IntoSet
    fun sunmySync(sync: SunmySync): SyncParticipant = sync

    @Provides @IntoSet
    fun catalogSync(sync: CatalogSync): SyncParticipant = sync

    @Provides @IntoSet
    fun orderSync(sync: OrderSync): SyncParticipant = sync

    @Provides @Singleton
    fun marketplace(database: AppDatabase, buyer: BuyerRepository, scheduler: SyncScheduler, stock: StockAdjustmentsRemote) =
        MarketplaceRepositories(database, buyer, scheduler::enqueue,
            if (BuildConfig.COMMERCIAL_SYNC_ENABLED) { uid, product, operation, quantity ->
                stock.replenish(uid, product, operation, quantity)
                scheduler.enqueue(uid)
            } else null)
}
