package com.proyecto.myapplicationtinkuy.ui.quote

import com.proyecto.myapplicationtinkuy.model.quote.Proposal
import com.proyecto.myapplicationtinkuy.model.quote.ProposalStatus
import com.proyecto.myapplicationtinkuy.model.quote.blocksNewProposal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProposalPresentationTest {
    @Test
    // Comprueba que se puedan ingresar precios en soles sin redondeo.
    fun acceptsPricesInSolesWithoutRounding() {
        assertEquals(2550L, proposalPriceCents("25,50"))
        assertEquals(2550L, proposalPriceCents("25.50"))
        assertEquals(5000L, proposalPriceCents("50.00"))
        assertEquals(4550L, proposalPriceCents("45.50"))
        assertNull(proposalPriceCents("1.001"))
        assertNull(proposalPriceCents("0"))
        assertNull(proposalPriceCents("1E9"))
        assertNull(proposalPriceCents("999999999999999999999"))
    }

    @Test
    // Comprueba que una propuesta vigente o aceptada impida una segunda respuesta.
    fun validPendingOrAcceptedProposalBlocksAnotherResponse() {
        val today = LocalDate.of(2026, 12, 8)
        val pending = Proposal("id", "request", "buyer", "seller", 1000, 3000, 2,
            today.toString(), ProposalStatus.PENDING, 1L, 1L)
        assertTrue(pending.blocksNewProposal(today))
        assertTrue(pending.copy(syncStatus = "SYNCED").blocksNewProposal(today))
        assertFalse(pending.copy(syncStatus = "CREATE_REJECTED").blocksNewProposal(today))
        assertFalse(pending.copy(status = ProposalStatus.REPLACED).blocksNewProposal(today))
        assertFalse(pending.blocksNewProposal(today.plusDays(1)))
        assertFalse(pending.copy(status = ProposalStatus.REJECTED).blocksNewProposal(today))
        assertTrue(pending.copy(status = ProposalStatus.ACCEPTED).blocksNewProposal(today.plusDays(1)))
    }
}
