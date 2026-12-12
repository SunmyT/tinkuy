package com.proyecto.myapplicationtinkuy.ui.components

import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeGreetingTest {
    @Test
    // Comprueba que el saludo cambie a la hora local definida.
    fun selectsGreetingAtTheExactLocalBoundaries() {
        val times = mapOf(
            "00:00" to GreetingPeriod.NIGHT,
            "04:59" to GreetingPeriod.NIGHT,
            "05:00" to GreetingPeriod.MORNING,
            "11:59" to GreetingPeriod.MORNING,
            "12:00" to GreetingPeriod.AFTERNOON,
            "18:59" to GreetingPeriod.AFTERNOON,
            "19:00" to GreetingPeriod.NIGHT,
            "23:59" to GreetingPeriod.NIGHT
        )
        times.forEach { (time, expected) -> assertEquals(time, expected, greetingPeriod(LocalTime.parse(time))) }
    }

    @Test
    // Comprueba que el saludo muestre únicamente el nombre del perfil actual.
    fun usesOnlyTheNameSuppliedByTheCurrentProfile() {
        assertEquals("¡Buenos días, Ana!", GreetingPeriod.MORNING.message(" Ana "))
        assertEquals("¡Buenas tardes!", GreetingPeriod.AFTERNOON.message("  "))
        assertEquals("¡Buenas noches, José!", GreetingPeriod.NIGHT.message("José"))
    }
}
