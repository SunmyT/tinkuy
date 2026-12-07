package com.proyecto.myapplicationtinkuy.di

import android.content.Context
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import com.proyecto.myapplicationtinkuy.data.MarketplaceRepositories
import com.proyecto.myapplicationtinkuy.data.auth.AuthRepository
import com.proyecto.myapplicationtinkuy.data.auth.FirebaseAuthRepository
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.repository.BuyerRepository
import com.proyecto.myapplicationtinkuy.data.repository.RoomBuyerRepository
import com.proyecto.myapplicationtinkuy.sync.ProfileSync
import com.proyecto.myapplicationtinkuy.sync.SyncParticipant
import com.proyecto.myapplicationtinkuy.sync.SyncScheduler
import com.proyecto.myapplicationtinkuy.sync.SunmySync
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
    fun firebaseAuth(): FirebaseAuth = FirebaseAuth.getInstance()

    @Provides @Singleton
    fun firestore(): FirebaseFirestore = FirebaseFirestore.getInstance()

    @Provides @Singleton
    fun storage(): FirebaseStorage = FirebaseStorage.getInstance()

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

    @Provides @Singleton
    fun marketplace(database: AppDatabase, buyer: BuyerRepository, scheduler: SyncScheduler) =
        MarketplaceRepositories(database, buyer, scheduler::enqueue)
}
