package com.proyecto.myapplicationtinkuy

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.proyecto.myapplicationtinkuy.data.MarketplaceRepositories
import com.proyecto.myapplicationtinkuy.data.local.AppDatabase
import com.proyecto.myapplicationtinkuy.model.quote.Proposal
import com.proyecto.myapplicationtinkuy.model.quote.ProposalStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class UsbProposalRecoveryTest {
    @Test
    // Comprueba que una propuesta quede en cola si se pierde conexión y se envíe al recuperarla.
    fun queuedProposalSurvivesLostFirestoreConnection() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val fixture = InstrumentationRegistry.getArguments().getString("controlledQuote")
        assumeNotNull(fixture)
        check(BuildConfig.FIREBASE_EMULATORS && BuildConfig.COMMERCIAL_SYNC_ENABLED)
        val requestId = UUID.fromString(fixture).toString()
        val context = instrumentation.targetContext.applicationContext
        val application = context as TinkuyApplication
        val uid = withTimeout(20_000) {
            var account = application.auth.currentUser
            while (account == null) {
                delay(250)
                account = application.auth.currentUser
            }
            account.uid
        }
        val firestore = FirebaseFirestore.getInstance(FirebaseApp.getInstance("tinkuy-emulator"))
        val quoteRef = firestore.collection("quoteRequests").document(requestId)
        val remote = quoteRef.get(Source.SERVER).await()
        check(remote.getString("details") == "PRUEBA-AUTOMATIZADA-USB:$requestId")
        check(remote.getString("producerId") == uid && remote.getString("status") == "PENDING")
        val buyer = checkNotNull(remote.getString("buyerId"))
        val database = AppDatabase.get(context)
        application.scheduler.enqueue(uid)
        val local = withTimeout(45_000) {
            var request = database.quoteDao().find(buyer, requestId)
            while (request?.syncStatus != "SYNCED") {
                delay(250)
                request = database.quoteDao().find(buyer, requestId)
            }
            checkNotNull(request)
        }
        val offerId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val note = "PRUEBA-AUTOMATIZADA-USB: condiciones a medida"
        val repositories = MarketplaceRepositories(database, schedule = application.scheduler::enqueue)
        firestore.disableNetwork().await()
        try {
            repositories.proposals.create(uid, Proposal(
                offerId, requestId, buyer, uid, 4500, 4500L * local.quantity, 2,
                LocalDate.now(ZoneId.of("America/Lima")).plusDays(2).toString(), ProposalStatus.PENDING,
                now, now, details = note
            ))
            delay(2500)
            assertEquals("PENDING_CREATE", database.proposalDao().find(offerId, uid)?.syncStatus)
            assertEquals(note, database.proposalDao().find(offerId, uid)?.details)
        } finally {
            firestore.enableNetwork().await()
        }
        withTimeout(90_000) {
            while (database.proposalDao().find(offerId, uid)?.syncStatus != "SYNCED") delay(500)
        }
        assertEquals(offerId, quoteRef.get(Source.SERVER).await().getString("activeProposalId"))
        val offers = firestore.collection("proposals").whereEqualTo("producerId", uid).get(Source.SERVER).await()
            .documents.filter { it.getString("requestId") == requestId }
        assertEquals(listOf(offerId), offers.map { it.id })
        assertEquals(note, offers.single().getString("details"))
    }
}
