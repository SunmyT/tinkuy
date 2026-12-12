package com.proyecto.myapplicationtinkuy

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.proyecto.myapplicationtinkuy.data.MarketplaceRepositories
import com.proyecto.myapplicationtinkuy.data.auth.FirebaseAuthRepository
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.data.local.entity.QuoteEntity
import com.proyecto.myapplicationtinkuy.data.remote.CommercialOrdersRemote
import com.proyecto.myapplicationtinkuy.model.quote.Proposal
import com.proyecto.myapplicationtinkuy.model.quote.ProposalStatus
import com.proyecto.myapplicationtinkuy.sync.OrderSync
import com.proyecto.myapplicationtinkuy.sync.CartAndQuoteSync
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HistoricalPricesSyncTest {
    @Test
    // Comprueba que el descuento y los precios históricos se mantengan al editar el catálogo y sincronizar el pedido.
    fun priceSnapshotsSurviveCatalogEditsThroughProposalAndOrderSync() = runBlocking {
        assumeTrue(BuildConfig.FIREBASE_EMULATORS && BuildConfig.COMMERCIAL_SYNC_ENABLED)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val options = FirebaseOptions.Builder().setProjectId("demo-tinkuy-integration")
            .setApplicationId("1:1234567890:android:demo").setApiKey("demo-only").build()
        val buyerApp = FirebaseApp.initializeApp(context, options, "price-buyer-${UUID.randomUUID()}")
        val sellerApp = FirebaseApp.initializeApp(context, options, "price-seller-${UUID.randomUUID()}")
        val buyerDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val sellerDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            withTimeout(60_000) {
                val buyerAuth = FirebaseAuth.getInstance(buyerApp).apply { useEmulator(BuildConfig.FIREBASE_EMULATOR_HOST, 9099) }
                val sellerAuth = FirebaseAuth.getInstance(sellerApp).apply { useEmulator(BuildConfig.FIREBASE_EMULATOR_HOST, 9099) }
                val buyer = checkNotNull(buyerAuth.signInAnonymously().await().user).uid
                val seller = checkNotNull(sellerAuth.signInAnonymously().await().user).uid
                val buyerCloud = FirebaseFirestore.getInstance(buyerApp).apply { useEmulator(BuildConfig.FIREBASE_EMULATOR_HOST, 8080) }
                val sellerCloud = FirebaseFirestore.getInstance(sellerApp).apply { useEmulator(BuildConfig.FIREBASE_EMULATOR_HOST, 8080) }
                val buyerAccount = FirebaseAuthRepository(buyerAuth)
                val sellerAccount = FirebaseAuthRepository(sellerAuth)
                val buyerSync = CartAndQuoteSync(buyerDb, buyerCloud, buyerAccount)
                val sellerSync = CartAndQuoteSync(sellerDb, sellerCloud, sellerAccount)
                val productId = UUID.randomUUID().toString()
                val product = sellerCloud.collection("products").document(productId)
                product.set(mapOf(
                    "id" to productId, "ownerId" to seller, "name" to "Bolso de prueba", "description" to "",
                    "categoryId" to "textiles", "priceCents" to 5000L, "stock" to 5, "unit" to "unidad",
                    "isActive" to true, "catalogVersion" to 1, "updatedAt" to FieldValue.serverTimestamp()
                )).await()
                val catalogProduct = Product.Alpaca.toEntity().copy(id = productId, ownerId = seller,
                    name = "Bolso de prueba", priceCents = 5000L, stock = 5)
                buyerDb.categoryDao().upsertAll(fixtureCategories())
                sellerDb.categoryDao().upsertAll(fixtureCategories())
                buyerDb.productDao().upsert(catalogProduct)
                sellerDb.productDao().upsert(catalogProduct)
                val requestId = com.proyecto.myapplicationtinkuy.model.order.newCommercialId()
                val now = System.currentTimeMillis()
                buyerDb.quoteDao().insert(QuoteEntity(buyer, requestId, productId, "Bolso de prueba", "Productor",
                    2, "", now, producerId = seller, updatedAt = now))
                buyerSync.synchronize(buyer)
                sellerSync.synchronize(seller)

                val offerId = com.proyecto.myapplicationtinkuy.model.order.newCommercialId()
                MarketplaceRepositories(sellerDb).proposals.create(seller, Proposal(
                    offerId, requestId, buyer, seller, 4500, 9000, 2, "2099-01-01", ProposalStatus.PENDING,
                    now, now, originalUnitPriceCents = 5000
                ))
                sellerSync.synchronize(seller)
                assertEquals("SYNCED", sellerDb.proposalDao().find(offerId, seller)?.syncStatus)
                product.update("priceCents", 9500L, "updatedAt", FieldValue.serverTimestamp()).await()
                buyerSync.synchronize(buyer)
                val incomingOffer = checkNotNull(buyerDb.proposalDao().find(offerId, buyer))
                assertEquals(5000L, incomingOffer.originalUnitPriceCents)
                assertEquals(4500L, incomingOffer.unitPriceCents)

                val buyerRepositories = MarketplaceRepositories(buyerDb)
                val orderId = buyerRepositories.acceptProposal(buyer, offerId)
                assertEquals(orderId, buyerRepositories.acceptProposal(buyer, offerId))
                OrderSync(buyerDb, CommercialOrdersRemote(buyerCloud), buyerAccount).synchronize(buyer)
                product.update("priceCents", 12000L, "updatedAt", FieldValue.serverTimestamp()).await()
                OrderSync(sellerDb, CommercialOrdersRemote(sellerCloud), sellerAccount).synchronize(seller)
                for (local in listOf(buyerDb, sellerDb)) {
                    val order = checkNotNull(local.orderDao().findById(orderId))
                    assertEquals("SYNCED", order.order.syncStatus)
                    assertEquals(5000L, order.items.single().originalUnitPriceCents)
                    assertEquals(4500L, order.items.single().unitPriceCents)
                }
                val listed = product.get(Source.SERVER).await()
                assertEquals(3L, listed.getLong("stock"))
                assertEquals(2L, listed.getLong("reservedStock"))
            }
        } finally {
            buyerDb.close()
            sellerDb.close()
            buyerApp.delete()
            sellerApp.delete()
        }
    }
}
