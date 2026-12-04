package com.proyecto.myapplicationtinkuy

import com.proyecto.myapplicationtinkuy.model.order.OrderStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrderStatusTest {
    @Test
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
    fun pendingCannotJumpStraightToDelivered() {
        assertFalse(OrderStatus.PENDING.canTransitionTo(OrderStatus.DELIVERED))
    }

    @Test
    fun deliveredAndCanceledAreFinal() {
        assertTrue(OrderStatus.DELIVERED.isFinal)
        assertTrue(OrderStatus.CANCELED.isFinal)
        assertFalse(OrderStatus.PENDING.isFinal)
    }

    @Test
    fun trackingStageFollowsTheHappyPathAndCanceledHasNone() {
        assertEquals(0, OrderStatus.PENDING.stage)
        assertEquals(4, OrderStatus.DELIVERED.stage)
        assertNull(OrderStatus.CANCELED.stage)
    }
}
