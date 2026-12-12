package com.proyecto.myapplicationtinkuy.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class HistoricalOrderTest {
    private val id = "3c0706c2-ff02-42ef-99a4-887fcce7dc35"
    private val buyer = "buyer-fixture"
    private val item = mapOf(
        "productId" to "product-fixture", "name" to "Producto histórico",
        "quantity" to 2L, "unitPriceCents" to 2500L
    )

    // Prepara un pedido de ejemplo para comprobar cómo se leen sus campos.
    private fun order(producer: String) = mapOf(
        "id" to id, "buyerId" to buyer, "producerId" to producer, "sourceType" to "CART",
        "sourceId" to "old-cart", "status" to "PENDING", "createdDate" to "2026-12-06",
        "shippingCents" to 0L, "totalCents" to 5000L, "items" to listOf(item)
    )

    // Comprueba que los pedidos antiguos conserven sus participantes y líneas guardadas.
    @Test fun historicalOrdersPreserveRecordedParticipantsAndLines() {
        listOf(buyer, "unassigned").forEach { producer ->
            val decoded = requireNotNull(decodeRemoteOrder(id, order(producer), buyer))
            assertEquals("REMOTE_HISTORY", decoded.order.syncStatus)
            assertEquals(producer, decoded.order.producerId)
            assertEquals("old-cart", decoded.order.sourceId)
            assertEquals("Producto histórico", decoded.items.single().productName)
            assertEquals(2, decoded.items.single().quantity)
            assertEquals(2500L, decoded.items.single().unitPriceCents)
            assertNull(decodeRemoteOrder(id, order(producer), "another-account"))
        }
        assertNull(decodeRemoteOrder(id, order("unassigned"), "unassigned"))
    }

    // Comprueba que los pedidos actuales validen sus participantes y las líneas de compra.
    @Test fun canonicalOrdersRetainStrictParticipantAndItemChecks() {
        val fields = order("producer") - "createdDate" + ("createdAt" to 1796601600000L)
        assertNull(decodeRemoteOrder(id, fields, buyer))
        val canonical = fields + ("items" to listOf(item + ("productName" to "Producto")))
        assertNotNull(decodeRemoteOrder(id, canonical, buyer))
        assertNull(decodeRemoteOrder(id, canonical + ("producerId" to buyer), buyer))
        assertNull(decodeRemoteOrder(id, canonical + ("producerId" to "unassigned"), buyer))
    }

    // Comprueba que no se carguen pedidos históricos incompletos o inconsistentes.
    @Test fun incompleteOrInconsistentHistoryIsRejected() {
        val fields = order(buyer)
        assertNull(decodeRemoteOrder(id, fields + ("totalCents" to 1200L), buyer))
        assertNull(decodeRemoteOrder(id, fields + ("items" to listOf(item - "name")), buyer))
    }

    // Comprueba que un pedido agrupado conserve ambas líneas y valide los datos guardados.
    @Test fun groupedOrdersKeepBothLinesAndValidateTheirSnapshot() {
        val firstCart = "00000000-0000-4000-8000-000000000001"
        val secondCart = "00000000-0000-4000-8000-000000000002"
        val first = item + mapOf("cartId" to firstCart, "productName" to "Bolso",
            "quantity" to 1L, "unitPriceCents" to 8000L)
        val second = item + mapOf("cartId" to secondCart, "productId" to "wallet", "productName" to "Cartera",
            "quantity" to 1L, "unitPriceCents" to 9000L)
        val grouped = order("producer") - "createdDate" + mapOf(
            "createdAt" to 1796601600000L, "sourceId" to "${firstCart}_${secondCart}",
            "totalCents" to 17000L, "items" to listOf(first, second)
        )
        val decoded = requireNotNull(decodeRemoteOrder(id, grouped, buyer))
        assertEquals(listOf(8000L, 9000L), decoded.items.map { it.unitPriceCents })
        assertNull(decodeRemoteOrder(id, grouped + ("items" to listOf(first, first)), buyer))
        assertNull(decodeRemoteOrder(id, grouped + ("totalCents" to 16000L), buyer))
        assertNull(decodeRemoteOrder(id, grouped + ("sourceType" to "PROPOSAL"), buyer))
    }

    // Comprueba que un evento histórico conserve su actor, transición y fecha.
    @Test fun embeddedEventPreservesOriginalActorTransitionAndTime() {
        val event = mapOf("from" to null, "to" to "PENDING", "actorId" to buyer, "createdAt" to 1796601600000L)
        val decoded = requireNotNull(decodeRemoteOrderEvent(id, "old-event", event, embedded = true))
        assertEquals(buyer, decoded.actorId)
        assertNull(decoded.fromStatus)
        assertEquals("PENDING", decoded.toStatus)
        assertEquals(1796601600000L, decoded.createdAt)
        assertNull(decodeRemoteOrderEvent(id, "old-event", event))
        assertNull(decodeRemoteOrderEvent(id, "old-event", event + ("from" to 3), embedded = true))
    }
}
