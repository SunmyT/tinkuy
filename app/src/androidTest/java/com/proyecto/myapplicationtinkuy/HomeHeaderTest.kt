package com.proyecto.myapplicationtinkuy

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.proyecto.myapplicationtinkuy.ui.products.ProductUiState
import com.proyecto.myapplicationtinkuy.ui.screens.HomeScreen
import com.proyecto.myapplicationtinkuy.ui.theme.MyApplicationTinkuyTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeHeaderTest {
    @get:Rule val compose = createComposeRule()

    @Test
    // Comprueba que el saludo y las notificaciones quepan en dos tamaños de pantalla.
    fun greetingAndNotificationsFitAtBothViewportSizes() {
        val compact = mutableStateOf(true)
        compose.setContent {
            MyApplicationTinkuyTheme(darkTheme = false) {
                Box(Modifier.size(
                    width = if (compact.value) 270.dp else 350.dp,
                    height = if (compact.value) 380.dp else 580.dp
                )) {
                    HomeScreen(
                        go = {}, category = Category.All, selectCategory = {},
                        query = "", onQueryChange = {}, openProduct = {},
                        state = ProductUiState.Loading, onRetry = {}, profileName = "Ale"
                    )
                }
            }
        }
        for (narrow in listOf(true, false)) {
            compose.runOnIdle { compact.value = narrow }
            val greeting = compose.onNodeWithText("Ale", substring = true).assertIsDisplayed()
            val notifications = compose.onNodeWithContentDescription("Notificaciones").assertIsDisplayed()
            val greetingBounds = greeting.getUnclippedBoundsInRoot()
            val notificationBounds = notifications.getUnclippedBoundsInRoot()
            assertTrue(notificationBounds.top >= 37.dp)
            assertTrue(greetingBounds.right <= notificationBounds.left)
            assertTrue(greetingBounds.top < notificationBounds.bottom)
        }
    }
}
