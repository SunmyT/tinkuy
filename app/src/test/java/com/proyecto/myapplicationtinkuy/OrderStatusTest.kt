package com.proyecto.myapplicationtinkuy

import com.proyecto.myapplicationtinkuy.model.order.OrderStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrderStatusTest {
    @Test
    // Comprueba que solo se permitan los cambios de estado definidos para pedidos.
    fun allowsOnlyTheTransitionsDefinedInTheTeamContract() {
        val allowed = mapOf(
            OrderStatus.PENDING to setOf(OrderStatus.CONFIRMED, OrderStatus.CANCELED),
            OrderStatus.CONFIRMED to setOf(OrderStatus.IN_PRODUCTION, OrderStatus.CANCELED),
            OrderStatus.IN_PRODUCTION to setOf(OrderStatus.SHIPPED),
            OrderStatus.SHIPPED to setOf(OrderStatus.DELIVERED),
            OrderStatus.DELIVERED to emptySet(),
            OrderStatus.CANCELED to emptySet()
        )
        for (from in OrderStatus.entries) {
            for (to in OrderStatus.entries) {
                assertEquals("$from -> $to", to in allowed.getValue(from), from.canTransitionTo(to))
            }
        }
    }

    @Test
    // Comprueba que un pedido pendiente no se pueda marcar directamente como entregado.
    fun pendingCannotJumpStraightToDelivered() {
        assertFalse(OrderStatus.PENDING.canTransitionTo(OrderStatus.DELIVERED))
    }

    @Test
    // Comprueba que un pedido cancelado o entregado no admita más cambios de estado.
    fun deliveredAndCanceledAreFinal() {
        assertTrue(OrderStatus.DELIVERED.isFinal)
        assertTrue(OrderStatus.CANCELED.isFinal)
        assertFalse(OrderStatus.PENDING.isFinal)
    }

    @Test
    // Comprueba el orden de la línea de seguimiento y que un pedido cancelado no tenga etapa.
    fun trackingStageFollowsTheHappyPathAndCanceledHasNone() {
        assertEquals(0, OrderStatus.PENDING.stage)
        assertEquals(4, OrderStatus.DELIVERED.stage)
        assertNull(OrderStatus.CANCELED.stage)
    }
}
