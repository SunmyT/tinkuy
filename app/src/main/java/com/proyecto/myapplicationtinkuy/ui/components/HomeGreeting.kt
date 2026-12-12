package com.proyecto.myapplicationtinkuy.ui.components

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.proyecto.myapplicationtinkuy.AppIcon
import com.proyecto.myapplicationtinkuy.TinkuyIcon
import com.proyecto.myapplicationtinkuy.ui.theme.Ink
import com.proyecto.myapplicationtinkuy.ui.theme.TinkuyGreen
import java.time.LocalTime

internal enum class GreetingPeriod(private val greeting: String, val icon: AppIcon) {
    MORNING("Buenos días", AppIcon.Sunrise),
    AFTERNOON("Buenas tardes", AppIcon.Sun),
    NIGHT("Buenas noches", AppIcon.Moon);

    // Compone el saludo con el nombre de la cuenta cuando está disponible.
    fun message(profileName: String): String {
        val name = profileName.trim()
        return if (name.isEmpty()) "¡$greeting!" else "¡$greeting, $name!"
    }
}

// Elige el saludo de Inicio según la hora local.
internal fun greetingPeriod(time: LocalTime): GreetingPeriod = when (time.hour) {
    in 5..11 -> GreetingPeriod.MORNING
    in 12..18 -> GreetingPeriod.AFTERNOON
    else -> GreetingPeriod.NIGHT
}

@Composable
// Actualiza y muestra el saludo con el nombre del perfil.
internal fun HomeGreeting(profileName: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    var period by remember { mutableStateOf(greetingPeriod(LocalTime.now())) }
    LifecycleResumeEffect(context) {
        val receiver = object : BroadcastReceiver() {
            // Actualiza el saludo cuando el sistema notifica un cambio de hora.
            override fun onReceive(context: Context, intent: Intent) {
                period = greetingPeriod(LocalTime.now())
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        period = greetingPeriod(LocalTime.now())
        onPauseOrDispose { context.unregisterReceiver(receiver) }
    }
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(30.dp).background(TinkuyGreen.copy(alpha = 0.10f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            TinkuyIcon(period.icon, Modifier.size(17.dp), tint = TinkuyGreen)
        }
        Text(period.message(profileName), color = Ink, style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
    }
}
