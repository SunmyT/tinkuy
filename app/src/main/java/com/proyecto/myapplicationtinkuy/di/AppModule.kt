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
import com.proyecto.myapplicationtinkuy.sync.CartAndQuoteSync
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
    // Abre la base de datos local con las migraciones necesarias.
    fun database(@ApplicationContext context: Context): AppDatabase = AppDatabase.get(context)

    @Provides @Singleton
    // Configura Firebase para producción o para los emuladores según la compilación.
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
    // Prepara Firebase Authentication para el entorno activo.
    fun firebaseAuth(app: FirebaseApp): FirebaseAuth = FirebaseAuth.getInstance(app).apply {
        if (BuildConfig.FIREBASE_EMULATORS) useEmulator(BuildConfig.FIREBASE_EMULATOR_HOST, 9099)
    }

    @Provides @Singleton
    // Prepara Cloud Firestore para el entorno activo.
    fun firestore(app: FirebaseApp): FirebaseFirestore = FirebaseFirestore.getInstance(app).apply {
        if (BuildConfig.FIREBASE_EMULATORS) useEmulator(BuildConfig.FIREBASE_EMULATOR_HOST, 8080)
    }

    @Provides @Singleton
    // Crea el repositorio de autenticación que usa Firebase.
    fun auth(firebaseAuth: FirebaseAuth): AuthRepository = FirebaseAuthRepository(firebaseAuth)

    @Provides @Singleton
    // Construye el repositorio que guarda los datos de la cuenta.
    fun roomBuyer(database: AppDatabase, scheduler: SyncScheduler) =
        RoomBuyerRepository(database.buyerDao(), scheduler)

    @Provides
    // Construye el repositorio que guarda los datos de la cuenta.
    fun buyer(repository: RoomBuyerRepository): BuyerRepository = repository

    @Provides @IntoSet
    // Registra el componente que sincroniza los perfiles de las cuentas.
    fun profileSync(sync: ProfileSync): SyncParticipant = sync

    @Provides @IntoSet
    // Registra el componente que sincroniza carritos, solicitudes y propuestas.
    fun cartAndQuoteSync(sync: CartAndQuoteSync): SyncParticipant = sync

    @Provides @IntoSet
    // Registra el componente que sincroniza categorías, productos y perfiles públicos.
    fun catalogSync(sync: CatalogSync): SyncParticipant = sync

    @Provides @IntoSet
    // Registra el componente que sincroniza pedidos y cambios de estado.
    fun orderSync(sync: OrderSync): SyncParticipant = sync

    @Provides @Singleton
    // Entrega los repositorios que usa la aplicación para acceder a Room y Firebase.
    fun marketplace(database: AppDatabase, buyer: BuyerRepository, scheduler: SyncScheduler, stock: StockAdjustmentsRemote,
                    publicProducers: com.proyecto.myapplicationtinkuy.data.remote.PublicProducersRemote,
                    reviews: com.proyecto.myapplicationtinkuy.data.remote.OrderReviewsRemote,
                    commercialOrders: com.proyecto.myapplicationtinkuy.data.remote.CommercialOrdersRemote) =
        MarketplaceRepositories(database, buyer, scheduler::enqueue,
            if (BuildConfig.COMMERCIAL_SYNC_ENABLED) { uid, product, operation, quantity ->
                stock.replenish(uid, product, operation, quantity)
                scheduler.enqueue(uid)
            } else null, publicProducers, reviews, commercialOrders::observeSoldUnits)
}
