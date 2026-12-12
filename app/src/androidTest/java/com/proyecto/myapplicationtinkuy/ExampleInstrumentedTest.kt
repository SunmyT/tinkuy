package com.proyecto.myapplicationtinkuy

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4

import org.junit.Test
import org.junit.runner.RunWith

import org.junit.Assert.*

// Prueba básica para comprobar la instalación de la variante Android que se está validando.
@RunWith(AndroidJUnit4::class)
class ExampleInstrumentedTest {
    @Test
    // Comprueba que la prueba esté instalada junto a la variante correcta de Tinkuy.
    fun useAppContext() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals(BuildConfig.APPLICATION_ID, appContext.packageName)
    }
}
