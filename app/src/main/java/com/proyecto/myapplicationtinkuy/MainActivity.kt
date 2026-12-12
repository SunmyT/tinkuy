package com.proyecto.myapplicationtinkuy

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.proyecto.myapplicationtinkuy.data.MarketplaceRepositories
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import com.proyecto.myapplicationtinkuy.ui.theme.AppBackground
import com.proyecto.myapplicationtinkuy.ui.theme.MyApplicationTinkuyTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject internal lateinit var repositories: MarketplaceRepositories

    // Inicializa el componente cuando Android lo crea.
    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_MyApplicationTinkuy)
        super.onCreate(savedInstanceState)
        val lightBars = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.WHITE)
        enableEdgeToEdge(statusBarStyle = lightBars, navigationBarStyle = lightBars)
        setContent {
            MyApplicationTinkuyTheme(darkTheme = false) {
                Surface(Modifier.fillMaxSize(), color = AppBackground) {
                    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                        TinkuyApp(repositories)
                    }
                }
            }
        }
    }
}
