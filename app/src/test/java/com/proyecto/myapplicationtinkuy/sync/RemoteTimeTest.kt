package com.proyecto.myapplicationtinkuy.sync

import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RemoteTimeTest {
    @Test
    // Comprueba que las fechas numéricas y los objetos Timestamp se normalicen igual.
    fun normalizesNumericDatesAndTimestamp() {
        val millis = 1_760_245_200_000L
        assertEquals(millis, remoteMillis(millis / 1000))
        assertEquals(millis, remoteMillis(millis))
        assertEquals(millis, remoteMillis(millis * 1000))
        assertEquals(millis + 123, remoteMillis(Timestamp(millis / 1000, 123_000_000)))
    }

    @Test
    // Comprueba que se descarten las fechas ausentes o que tienen un formato desconocido.
    fun rejectsMissingAndUnrecognizedDates() {
        assertNull(remoteMillis(null))
        assertNull(remoteMillis("2025-10-12"))
        assertNull(remoteMillis(0))
        assertNull(remoteMillis(1_760_245_200.5))
    }
}
